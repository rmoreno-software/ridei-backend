package com.ridei.sessions.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.RecordSessionUseCase;
import com.ridei.sessions.domain.exception.MotorbikeNotFoundException;
import com.ridei.sessions.domain.exception.SessionIdConflictException;
import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.ContinuationIds;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.port.out.CatalogMergePort;
import com.ridei.sessions.domain.port.out.GaragePort;
import com.ridei.sessions.domain.port.out.NoticeRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.ContinuationSplitter;
import com.ridei.sessions.domain.service.UploadAssociation;

/**
 * Pujada d'una sessió (C§1.7). Idempotent per id de sessió.
 *
 * <ol>
 *   <li>Reintent: 200 amb la sessió tal com està; d'un altre pilot, 409.</li>
 *   <li>Validació (400) i moto (garage, 422).</li>
 *   <li>Associació, passos 0–3: seguir fusions, descartar el que no quadra, R13, R62, R86.</li>
 *   <li>Partir en continuacions de 6 h ⚙ (R63).</li>
 *   <li>Per a cada tros: processar ara si la pista és lliure (201) o encuar (202, D2).</li>
 * </ol>
 *
 * L'aportació d'hores i l'avís es desen a la mateixa transacció.
 */
public class RecordSessionService implements RecordSessionUseCase {

    private final SessionRepositoryPort sessionRepository;
    private final TelemetryRepositoryPort telemetryRepository;
    private final SiteCatalogPort catalog;
    private final CatalogMergePort merges;
    private final GaragePort garage;
    private final NoticeRepositoryPort notices;
    private final TrackReprocessor reprocessor;
    private final ProcessingSettings settings;
    private final Clock clock;

    public RecordSessionService(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, SiteCatalogPort catalog,
        CatalogMergePort merges, GaragePort garage, NoticeRepositoryPort notices, TrackReprocessor reprocessor,
        ProcessingSettings settings, Clock clock
    ) {
        this.sessionRepository = sessionRepository;
        this.telemetryRepository = telemetryRepository;
        this.catalog = catalog;
        this.merges = merges;
        this.garage = garage;
        this.notices = notices;
        this.reprocessor = reprocessor;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    @Transactional
    public RecordSessionResult record(RecordSessionCommand command) {
        Optional<Session> existing = sessionRepository.findById(command.sessionId());
        if (existing.isPresent()) {
            if (!existing.get().isOwnedBy(command.riderId())) throw new SessionIdConflictException();
            return new RecordSessionResult(existing.get(), false);
        }

        UploadAssociation.Request request = UploadAssociation.Request.of(
            command.venueId(), command.trackId(), command.layoutId(), command.fixedLevel());
        if (command.sessionId().equals(command.continuesSessionId())) {
            throw new IllegalArgumentException("A session cannot continue itself");
        }
        Telemetry telemetry = Telemetry.recorded(command.samples());
        List<Pause> pauses = Pause.sanitize(command.pauses(), telemetry.startedAt(), telemetry.endedAt());
        MotorbikeSnapshot motorbike = garage.findOwnMotorbike(command.motorbikeId())
            .orElseThrow(MotorbikeNotFoundException::new);
        Instant now = clock.instant();

        // Pas 0: fusions, recinte i associació per la traça.
        CatalogAssociationStep.Outcome step = new CatalogAssociationStep(catalog, merges, settings)
            .resolve(request, telemetry, pauses, motorbike.categoryGroup());
        UploadAssociation.Result association = step.result();
        SiteVenue venue = step.venue();

        // Continuacions (R63): la primera conserva l'id; les següents, UUID v5.
        SessionId previous = previousOf(command);
        List<ContinuationSplitter.Piece> pieces = ContinuationSplitter.split(telemetry.samples(), pauses, settings.continuationMillis());
        List<SessionId> ids = new ArrayList<>();
        for (int n = 0; n < pieces.size(); n++) ids.add(n == 0 ? command.sessionId() : ContinuationIds.of(command.sessionId(), n));

        boolean firstPending = false;
        for (int n = 0; n < pieces.size(); n++) {
            ContinuationSplitter.Piece piece = pieces.get(n);
            Telemetry samples = Telemetry.reconstitute(piece.samples());
            Continuation continuation = new Continuation(n == 0 ? previous : ids.get(n - 1), n + 1 < ids.size() ? ids.get(n + 1) : null);
            Session session = Session.received(ids.get(n), command.riderId(), association.association(), motorbike,
                command.name(), command.conditions(), command.notes(), command.timeZone(), samples, piece.pauses(),
                command.altitudeSource(), continuation, now);
            sessionRepository.save(session);
            telemetryRepository.save(session.id(), samples);
            boolean processed = reprocessor.processUpload(session, samples, venue);
            if (n == 0) firstPending = !processed;
        }
        linkNeighbours(command, previous, ids);
        association.notice().ifPresent(type -> notices.save(Notice.of(command.riderId(), type, ids, now)));

        Session first = sessionRepository.findById(command.sessionId()).orElseThrow();
        return new RecordSessionResult(first, true, firstPending);
    }

    /** {@code continuesSessionId} d'un altre pilot s'ignora en silenci (C§1.7). Si encara no s'ha pujat, l'enllaç es manté. */
    private SessionId previousOf(RecordSessionCommand command) {
        if (command.continuesSessionId() == null) return null;
        Optional<Session> previous = sessionRepository.findById(command.continuesSessionId());
        if (previous.isEmpty()) return command.continuesSessionId();
        return previous.get().isOwnedBy(command.riderId()) ? previous.get().id() : null;
    }

    /** L'anterior ja pujada, i la següent si ja s'havia pujat abans que aquesta (R63). */
    private void linkNeighbours(RecordSessionCommand command, SessionId previous, List<SessionId> ids) {
        if (previous != null) {
            sessionRepository.findById(previous).ifPresent(session -> {
                session.linkNext(ids.get(0));
                sessionRepository.save(session);
            });
        }
        SessionId last = ids.get(ids.size() - 1);
        for (Session next : sessionRepository.findByPreviousSession(last)) {
            if (!next.isOwnedBy(command.riderId())) continue;
            sessionRepository.findById(last).ifPresent(session -> {
                session.linkNext(next.id());
                sessionRepository.save(session);
            });
        }
    }
}
