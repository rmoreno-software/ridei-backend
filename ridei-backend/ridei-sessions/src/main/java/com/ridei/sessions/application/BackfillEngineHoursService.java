package com.ridei.sessions.application;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.BackfillEngineHoursUseCase;
import com.ridei.sessions.domain.model.EngineHoursContribution;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.ProcessingPolicy;
import com.ridei.sessions.domain.service.SessionMetricsCalculator;

/**
 * R81: amb traça, el temps en moviment amb el perfil que toca per R54 (no el desat, D10); sense
 * traça, la durada com a estimada. Se salta les sessions amb la pista sense resoldre (D10).
 */
public class BackfillEngineHoursService implements BackfillEngineHoursUseCase {

    private final SessionRepositoryPort sessions;
    private final TelemetryRepositoryPort telemetry;
    private final EngineHoursRepositoryPort engineHours;
    private final ProcessingSettings settings;

    public BackfillEngineHoursService(
        SessionRepositoryPort sessions, TelemetryRepositoryPort telemetry, EngineHoursRepositoryPort engineHours, ProcessingSettings settings
    ) {
        this.sessions = sessions;
        this.telemetry = telemetry;
        this.engineHours = engineHours;
        this.settings = settings;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionId> pending() {
        return engineHours.findSessionsWithout();
    }

    @Override
    @Transactional
    public boolean backfill(SessionId sessionId) {
        Session session = sessions.findById(sessionId).orElse(null);
        if (session == null) return false;
        SessionAssociation association = session.association();
        if (association.track() == null && association.layout() != null) return false;
        if (engineHours.findByRider(session.riderId()).stream().anyMatch(c -> c.sessionId().equals(sessionId))) return false;
        Telemetry samples = telemetry.findBySessionId(sessionId).orElse(null);
        if (samples == null) {
            engineHours.save(EngineHoursContribution.estimated(session));
            return true;
        }
        ProcessingProfile profile = ProcessingPolicy.decide(association.track(), association.layout() != null,
            session.motorbike().categoryGroup()).profile();
        long moving = SessionMetricsCalculator.calculate(samples, profile, session.pauses(), settings).metrics().movingMillis();
        engineHours.save(EngineHoursContribution.measured(session, moving));
        return true;
    }
}
