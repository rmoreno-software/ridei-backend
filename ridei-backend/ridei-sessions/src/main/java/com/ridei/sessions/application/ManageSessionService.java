package com.ridei.sessions.application;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.DeleteSessionUseCase;
import com.ridei.sessions.application.port.in.EditSessionUseCase;
import com.ridei.sessions.application.port.in.RecalculateSessionUseCase;
import com.ridei.sessions.domain.exception.LayoutNotFoundException;
import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.port.out.CatalogMergePort;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;
import com.ridei.sessions.domain.port.out.NoticeRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.UploadAssociation;

/** Editar, recalcular y borrar una sesión propia. */
public class ManageSessionService implements EditSessionUseCase, RecalculateSessionUseCase, DeleteSessionUseCase {

    private final SessionRepositoryPort sessionRepository;
    private final TelemetryRepositoryPort telemetryRepository;
    private final SiteCatalogPort catalog;
    private final TrackReprocessor reprocessor;
    private final EngineHoursRepositoryPort engineHours;
    private final NoticeRepositoryPort notices;
    private final CatalogAssociationStep associationStep;
    private final Clock clock;

    public ManageSessionService(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, SiteCatalogPort catalog,
        CatalogMergePort merges, NoticeRepositoryPort notices, TrackReprocessor reprocessor, EngineHoursRepositoryPort engineHours,
        ProcessingSettings settings, Clock clock
    ) {
        this.sessionRepository = sessionRepository;
        this.telemetryRepository = telemetryRepository;
        this.catalog = catalog;
        this.reprocessor = reprocessor;
        this.engineHours = engineHours;
        this.notices = notices;
        this.associationStep = new CatalogAssociationStep(catalog, merges, settings);
        this.clock = clock;
    }

    @Override
    @Transactional
    public Session edit(EditSessionCommand command) {
        Session session = OwnedSessions.require(sessionRepository, command.riderId(), command.sessionId());
        session.editDetails(command.name(), command.conditions(), command.notes(), clock.instant());
        sessionRepository.save(session);
        return session;
    }

    /**
     * Torna a processar la sessió amb el catàleg actual, sense canviar l'associació fixada (R89,
     * C§1.8). Reemplaça l'aportació d'hores (R50). Si la pista està ocupada, queda
     * {@code REPROCESSING} (pla §0.10).
     */
    @Override
    @Transactional
    public Session recalculate(RiderId riderId, SessionId sessionId) {
        Session session = OwnedSessions.require(sessionRepository, riderId, sessionId);
        // Sin muestras (422) antes de llamar al catálogo (D9): así no se depende de circuits para fallar.
        Telemetry telemetry = OwnedSessions.storedTelemetryOf(telemetryRepository, session);
        SiteVenue venue = reprocessor.venueOf(session, catalog);
        if (isStale(session.association(), venue)) {
            // El recinte, la pista o el traçat ja no hi són. Si s'han fusionat, se segueix la fusió
            // com al pas 0 de la pujada (decisió 2026-12-22); si no, el traçat esborrat continua
            // sent VEL-28 (422, la sessió no canvia).
            SessionAssociation current = session.association();
            Optional<UploadAssociation.Request> merged = associationStep.merged(new UploadAssociation.Request(
                current.venue().id(), current.track() == null ? null : current.track().id(),
                current.layout() == null ? null : current.layout().id(), current.fixedLevel()));
            if (merged.isPresent()) {
                CatalogAssociationStep.Outcome step = associationStep.resolve(
                    merged.get(), telemetry, session.pauses(), session.motorbike().categoryGroup());
                session.reassociate(step.result().association());
                step.result().notice().ifPresent(type ->
                    notices.save(Notice.of(riderId, type, List.of(session.id()), clock.instant())));
                venue = step.venue();
            } else if (current.layout() != null) {
                throw new LayoutNotFoundException();
            }
        }
        reprocessor.reprocess(session, telemetry, venue);
        session.touch(clock.instant());
        sessionRepository.save(session);
        return session;
    }

    /** L'associació apunta a un recinte, pista o traçat que el catàleg ja no té. */
    private static boolean isStale(SessionAssociation association, SiteVenue venue) {
        if (association.venue() == null) return false;
        if (venue == null) return true;
        if (association.track() != null && venue.track(association.track().id()).isEmpty()) return true;
        return association.layout() != null && venue.trackOfLayout(association.layout().id()).isEmpty();
    }

    /**
     * També treu l'aportació d'hores (R50, END-24 c). No esborra les continuacions: a la sessió
     * enllaçada, l'id corresponent passa a {@code null} (C§1.8).
     */
    @Override
    @Transactional
    public void delete(RiderId riderId, SessionId sessionId) {
        Session session = OwnedSessions.require(sessionRepository, riderId, sessionId);
        Continuation links = session.continuation();
        for (SessionId neighbour : new SessionId[] {links.previousSessionId(), links.nextSessionId()}) {
            if (neighbour == null) continue;
            sessionRepository.findById(neighbour).filter(n -> n.isOwnedBy(riderId)).ifPresent(n -> {
                n.unlinkContinuation(sessionId);
                sessionRepository.save(n);
            });
        }
        engineHours.deleteBySession(sessionId);
        sessionRepository.delete(sessionId);
    }
}
