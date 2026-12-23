package com.ridei.sessions.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.ChangeSessionAssociationUseCase;
import com.ridei.sessions.domain.exception.CatalogMismatchException;
import com.ridei.sessions.domain.exception.LayoutRequiredException;
import com.ridei.sessions.domain.exception.SessionHasNoSamplesException;
import com.ridei.sessions.domain.exception.SessionNotFoundException;
import com.ridei.sessions.domain.model.AssociatedLayout;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.UploadAssociation;

/**
 * C§1.10: associar, triar o corregir (R13, R62, R86, R87, R89). Es valida contra el catàleg amb el
 * token del pilot. S'aplica a tota la continuació (R63); una sessió que ja queda igual no es
 * reprocessa (idempotent).
 */
public class ChangeAssociationService implements ChangeSessionAssociationUseCase {

    private final SessionRepositoryPort sessions;
    private final TelemetryRepositoryPort telemetry;
    private final SiteCatalogPort catalog;
    private final TrackReprocessor reprocessor;
    private final Clock clock;

    public ChangeAssociationService(
        SessionRepositoryPort sessions, TelemetryRepositoryPort telemetry, SiteCatalogPort catalog, TrackReprocessor reprocessor, Clock clock
    ) {
        this.sessions = sessions;
        this.telemetry = telemetry;
        this.catalog = catalog;
        this.reprocessor = reprocessor;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Session change(ChangeAssociationCommand command) {
        Session session = sessions.findById(command.sessionId()).filter(s -> s.isOwnedBy(command.riderId()))
            .orElseThrow(SessionNotFoundException::new);
        List<Session> chain = continuationOf(session);
        for (Session linked : chain) {
            if (!telemetry.existsBySessionId(linked.id())) throw new SessionHasNoSamplesException();
        }
        SiteVenue venue = command.noVenue() ? null : catalog.findSite(command.venueId()).orElseThrow(
            () -> new CatalogMismatchException("The venue does not exist"));
        SessionAssociation association = command.noVenue() ? SessionAssociation.fixedNoVenue() : associationFor(command, venue);

        Set<TrackId> oldTracks = new LinkedHashSet<>();
        for (Session linked : chain) {
            if (linked.association().equals(association)) continue;
            if (linked.association().track() != null) oldTracks.add(linked.association().track().id());
            linked.reassociate(association);
            linked.touch(clock.instant());
            Telemetry samples = telemetry.findBySessionId(linked.id()).orElseThrow(SessionHasNoSamplesException::new);
            reprocessor.reprocess(linked, samples, venue);
        }
        if (association.track() != null) oldTracks.remove(association.track().id());
        // R87: la pista antiga també es reprocessa (a F1 no hi ha trams a treure).
        oldTracks.forEach(reprocessor::reprocessTrack);
        return sessions.findById(session.id()).orElse(session);
    }

    /** Queda fixat el nivell més baix enviat i tots els de sobre (R89). */
    private static SessionAssociation associationFor(ChangeAssociationCommand command, SiteVenue venue) {
        SiteTrack track = venue.track(command.trackId()).orElseThrow(() -> new CatalogMismatchException("The track is not in the venue"));
        if (!UploadAssociation.needsLayout(track)) {
            // TRAIL_NETWORK o trial: no tenen traçats (R3, R55).
            if (command.layoutId() != null) throw new CatalogMismatchException("This track has no layouts");
            return new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.TRACK, venue.ref(), track.ref(), null, List.of(), null);
        }
        if (track.layouts().isEmpty()) {
            // R92: pendent de traçat.
            if (command.layoutId() != null) throw new CatalogMismatchException("This track has no layouts yet");
            return new SessionAssociation(AssociationStatus.PENDING_LAYOUT, FixedLevel.TRACK, venue.ref(), track.ref(), null, List.of(), null);
        }
        if (command.layoutId() == null) throw new LayoutRequiredException();
        SiteLayout layout = track.layout(command.layoutId()).orElseThrow(() -> new CatalogMismatchException("The layout is not in the track"));
        return SessionAssociation.fixedLayout(venue.ref(), track.ref(), new AssociatedLayout(layout.id(), layout.name(), layout.timeable()));
    }

    /** La sessió i totes les enllaçades per continuació (R63), en ordre. */
    private List<Session> continuationOf(Session session) {
        List<Session> chain = new ArrayList<>();
        Session first = session;
        Set<SessionId> seen = new HashSet<>();
        seen.add(session.id());
        while (first.continuation().previousSessionId() != null) {
            Session previous = sessions.findById(first.continuation().previousSessionId()).orElse(null);
            if (previous == null || !previous.isOwnedBy(session.riderId()) || !seen.add(previous.id())) break;
            first = previous;
        }
        chain.add(first);
        Session current = first;
        while (current.continuation().nextSessionId() != null) {
            Session next = sessions.findById(current.continuation().nextSessionId()).orElse(null);
            if (next == null || !next.isOwnedBy(session.riderId()) || chain.stream().anyMatch(s -> s.id().equals(next.id()))) break;
            chain.add(next);
            current = next;
        }
        return chain;
    }
}
