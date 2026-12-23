package com.ridei.sessions.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.ridei.sessions.domain.model.EngineHoursContribution;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.GateDiscardPolicy;
import com.ridei.sessions.domain.service.SessionProcessor;

/**
 * Únic camí cap a {@link SessionProcessor} (pla §0.10, R79). Les sessions d'una pista es processen
 * d'una en una: si la pista està lliure (lock i cap feina pendent) es processa a la mateixa
 * petició; si no, s'encua i la sessió queda {@code PENDING} (pujada) o {@code REPROCESSING} (la
 * resta). Les sessions sense pista no fan cua.
 *
 * <p>No és un cas d'ús: el fan servir els serveis d'escriptura dins de la seva transacció.
 */
public class TrackReprocessor {

    private final SessionRepositoryPort sessions;
    private final TelemetryRepositoryPort telemetry;
    private final ProcessingQueuePort queue;
    private final EngineHoursRepositoryPort engineHours;
    private final GateDiscardRepositoryPort gateDiscards;
    private final GateCrossingRepositoryPort gateCrossings;
    private final ProcessingSettings settings;
    private final Clock clock;

    public TrackReprocessor(
        SessionRepositoryPort sessions, TelemetryRepositoryPort telemetry, ProcessingQueuePort queue,
        EngineHoursRepositoryPort engineHours, GateDiscardRepositoryPort gateDiscards, GateCrossingRepositoryPort gateCrossings,
        ProcessingSettings settings, Clock clock
    ) {
        this.sessions = sessions;
        this.telemetry = telemetry;
        this.queue = queue;
        this.engineHours = engineHours;
        this.gateDiscards = gateDiscards;
        this.gateCrossings = gateCrossings;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Sessió acabada de pujar (ja desada amb la seva telemetria). Amb el recinte ja llegit, per no
     * tornar a cridar circuits.
     *
     * @return {@code true} si s'ha processat ara (201); {@code false} si queda {@code PENDING} (202)
     */
    public boolean processUpload(Session session, Telemetry samples, SiteVenue venue) {
        TrackId track = trackOf(session);
        if (track != null && !trackIsFree(track)) {
            queue.enqueueUpload(session.id(), track, clock.instant());
            return false;
        }
        processNow(session, samples, venue);
        return true;
    }

    /**
     * Torna a processar una sessió amb el catàleg actual (recàlcul, associació, porta). Sense traça no
     * fa res (R67).
     *
     * @return {@code true} si s'ha processat ara; {@code false} si queda encuada
     */
    public boolean reprocess(Session session, SiteCatalogPort catalog) {
        Telemetry samples = telemetry.findBySessionId(session.id()).orElse(null);
        if (samples == null) return false;
        return reprocess(session, samples, venueOf(session, catalog));
    }

    /** Com {@link #reprocess(Session, SiteCatalogPort)}, amb la telemetria i el recinte ja llegits. */
    public boolean reprocess(Session session, Telemetry samples, SiteVenue venue) {
        TrackId track = trackOf(session);
        if (track != null && !trackIsFree(track)) {
            enqueue(session, track);
            return false;
        }
        processNow(session, samples, venue);
        return true;
    }

    /** Encua el reprocessament de totes les sessions amb traça de la pista, en ordre de gravació. */
    public void reprocessTrack(TrackId track) {
        for (Session session : sessions.findByTrack(track)) {
            if (!telemetry.existsBySessionId(session.id())) continue;
            enqueue(session, track);
        }
    }

    /** Encua una sessió amb traça; sense pista, la processa ara. */
    public void enqueueOrProcess(Session session, SiteCatalogPort catalog) {
        if (!telemetry.existsBySessionId(session.id())) return;
        TrackId track = trackOf(session);
        if (track == null) {
            reprocess(session, catalog);
            return;
        }
        enqueue(session, track);
    }

    /**
     * Després d'un canvi del catàleg (C§1.4): s'encua si té pista; sense pista es processa ja amb el
     * recinte que ja s'ha llegit, sense tornar a cridar circuits. Sense traça (R67) només es desa.
     */
    public void enqueueOrProcess(Session session, SiteVenue venue) {
        Telemetry samples = telemetry.findBySessionId(session.id()).orElse(null);
        TrackId track = trackOf(session);
        if (samples == null) {
            sessions.save(session);
            return;
        }
        if (track == null) {
            processNow(session, samples, venue);
            return;
        }
        enqueue(session, track);
    }

    /** Processa ja: el lock de la pista ja és pres (o la sessió no en té). El fa servir també el worker. */
    public void processNow(Session session, Telemetry samples, SiteVenue venue) {
        TrackId track = trackOf(session);
        Instant now = clock.instant();
        List<GeoPoint> excluded = track == null ? List.of()
            : GateDiscardPolicy.excludedCenters(gateDiscards.findByTrackAndRider(track, session.riderId()), session.riderId(), now, settings);
        Double shortest = track == null ? null : sessions.shortestValidNetworkLapMeters(track).orElse(null);

        SessionProcessor.Result result = SessionProcessor.process(session.processingInput(samples, venue, excluded, shortest, settings));
        session.applyProcessing(result);
        sessions.save(session);
        engineHours.save(EngineHoursContribution.measured(session));
        gateCrossings.replaceForSession(session.id(),
            track == null ? List.of() : result.crossingRecords(session.id(), session.riderId(), track));
    }

    public SiteVenue venueOf(Session session, SiteCatalogPort catalog) {
        if (session.association().venue() == null) return null;
        return catalog.findSite(session.association().venue().id()).orElse(null);
    }

    private void enqueue(Session session, TrackId track) {
        session.markReprocessing();
        sessions.save(session);
        queue.enqueueReprocess(session.id(), track, session.startedAt(), clock.instant());
    }

    private boolean trackIsFree(TrackId track) {
        return queue.tryLockTrack(track) && !queue.hasPending(track);
    }

    private static TrackId trackOf(Session session) {
        return session.association().track() != null ? session.association().track().id() : null;
    }
}
