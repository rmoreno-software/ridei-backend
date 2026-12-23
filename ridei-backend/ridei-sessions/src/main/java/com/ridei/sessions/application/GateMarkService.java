package com.ridei.sessions.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.GateMarkUseCase;
import com.ridei.sessions.domain.exception.GateDirectionDecidedException;
import com.ridei.sessions.domain.exception.GateDirectionRequiredException;
import com.ridei.sessions.domain.exception.GateProposalsDisabledException;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.port.out.GateWriterPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.GateCrossingDetector;
import com.ridei.sessions.domain.service.GateDirectionPolicy;

/** C§1.9, R58, R88: el sentit de la porta el decideixen els creuaments del pilot a totes les seves sessions de la pista. */
public class GateMarkService implements GateMarkUseCase {

    private final SessionRepositoryPort sessions;
    private final TelemetryRepositoryPort telemetry;
    private final GateWriterPort gateWriter;
    private final TrackReprocessor reprocessor;
    private final ProcessingSettings settings;

    public GateMarkService(
        SessionRepositoryPort sessions, TelemetryRepositoryPort telemetry, GateWriterPort gateWriter, TrackReprocessor reprocessor,
        ProcessingSettings settings
    ) {
        this.sessions = sessions;
        this.telemetry = telemetry;
        this.gateWriter = gateWriter;
        this.reprocessor = reprocessor;
        this.settings = settings;
    }

    @Override
    @Transactional(readOnly = true)
    public Preview preview(RiderId riderId, SessionId sessionId, Gate line) {
        return preview(GateProposalService.ownedNetworkSession(sessions, riderId, sessionId), line);
    }

    @Override
    @Transactional
    public Session mark(RiderId riderId, SessionId sessionId, Gate line, Orientation orientation) {
        if (line == null || orientation == null) throw new IllegalArgumentException("Line and orientation are required");
        Session session = GateProposalService.ownedNetworkSession(sessions, riderId, sessionId);
        TrackContext context = session.processing().trackContext();
        if (context != null && context.gateProposalsDisabled()) throw new GateProposalsDisabledException();
        Preview preview = preview(session, line);
        if (orientation == Orientation.MAJORITY && preview.directionRequired()) throw new GateDirectionRequiredException();
        if (orientation == Orientation.AS_SENT && !preview.directionRequired()) throw new GateDirectionDecidedException();
        Gate oriented = orientation == Orientation.MAJORITY ? preview.line() : line;
        TrackId track = session.association().track().id();
        gateWriter.createRiderGate(session.association().venue().id(), track, oriented);
        reprocessor.reprocessTrack(track);
        return sessions.findById(sessionId).orElse(session);
    }

    /**
     * R88: creuaments de la línia a totes les sessions del pilot a la pista. Amb sentit majoritari,
     * la línia s'orienta perquè sigui el sentit de la porta; si no, pel primer creuament d'aquesta
     * sessió (el sentit per defecte de la fletxa), o tal com arriba si no la creua.
     */
    private Preview preview(Session session, Gate line) {
        if (line == null) throw new IllegalArgumentException("A line is required");
        List<LapDirection> directions = new ArrayList<>();
        LapDirection here = null;
        for (Session riderSession : sessions.findByTrack(session.association().track().id())) {
            if (!riderSession.isOwnedBy(session.riderId())) continue;
            Telemetry samples = telemetry.findBySessionId(riderSession.id()).orElse(null);
            if (samples == null) continue;
            List<GateCrossingDetector.Crossing> crossings =
                GateCrossingDetector.detect(samples.samples(), line, riderSession.processing().profile(), settings);
            crossings.forEach(c -> directions.add(c.direction()));
            if (riderSession.id().equals(session.id()) && !crossings.isEmpty()) here = crossings.get(0).direction();
        }
        Optional<LapDirection> majority = GateDirectionPolicy.majority(directions);
        LapDirection forward = majority.orElse(here);
        Gate oriented = forward == LapDirection.REVERSE ? line.reversed() : line;
        return new Preview(directions.size(), majority.isEmpty(), oriented);
    }
}
