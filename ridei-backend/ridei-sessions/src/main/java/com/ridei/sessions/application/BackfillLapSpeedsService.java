package com.ridei.sessions.application;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.BackfillLapSpeedsUseCase;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;

/**
 * Velocidad de vueltas antiguas (R14, C6): rellena solo las vueltas sin rango, <b>sin volver a
 * cronometrar</b> (tiempos, validez y {@code updatedAt} no cambian). Una sesión sin muestras se
 * queda pendiente y se reintenta en el siguiente arranque (R15).
 */
public class BackfillLapSpeedsService implements BackfillLapSpeedsUseCase {

    private final SessionRepositoryPort sessionRepository;
    private final TelemetryRepositoryPort telemetryRepository;

    public BackfillLapSpeedsService(SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository) {
        this.sessionRepository = sessionRepository;
        this.telemetryRepository = telemetryRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SessionId> pending() {
        return sessionRepository.findIdsWithLapsLackingSpeed();
    }

    @Override
    @Transactional
    public boolean backfill(SessionId sessionId) {
        Session session = sessionRepository.findById(sessionId).orElse(null);
        if (session == null || !session.lacksLapSpeeds()) return false;
        Telemetry telemetry = telemetryRepository.findBySessionId(sessionId).orElse(null);
        if (telemetry == null) return false;
        session.backfillLapSpeeds(telemetry);
        sessionRepository.save(session);
        return true;
    }
}
