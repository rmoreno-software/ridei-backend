package com.ridei.sessions.domain.model;

import java.time.Instant;

/**
 * Aportació d'una sessió a les hores de motor d'una moto (R50): una per sessió, que es crea o es
 * reemplaça en processar-la i desapareix en esborrar-la.
 *
 * @param sessionStartedAt per triar el nom de la moto de la sessió més recenta (C§1.11)
 */
public record EngineHoursContribution(
    SessionId sessionId, RiderId riderId, MotorbikeId motorbikeId, String motorbikeName, Instant sessionStartedAt,
    long millis, EngineHoursOrigin origin
) {

    public EngineHoursContribution {
        if (sessionId == null || riderId == null || motorbikeId == null || sessionStartedAt == null || origin == null) {
            throw new IllegalArgumentException("Every engine hours field is required");
        }
        if (motorbikeName == null || motorbikeName.isBlank()) throw new IllegalArgumentException("Motorbike name is required");
        if (millis < 0) throw new IllegalArgumentException("Engine time cannot be negative");
    }

    /** Sessió processada: el seu temps en moviment (R49, R50). */
    public static EngineHoursContribution measured(Session session) {
        if (session.processing().metrics() == null) throw new IllegalArgumentException("A processed session is required");
        return of(session, session.processing().metrics().movingMillis(), EngineHoursOrigin.MEASURED);
    }

    /** Temps en moviment calculat a part (hores inicials, R81: amb el perfil que toca per R54). */
    public static EngineHoursContribution measured(Session session, long movingMillis) {
        return of(session, movingMillis, EngineHoursOrigin.MEASURED);
    }

    /** Sessió sense traça: la seva durada, com a estimada (R81). */
    public static EngineHoursContribution estimated(Session session) {
        return of(session, Math.max(0, session.endedAt().toEpochMilli() - session.startedAt().toEpochMilli()), EngineHoursOrigin.ESTIMATED);
    }

    private static EngineHoursContribution of(Session session, long millis, EngineHoursOrigin origin) {
        MotorbikeSnapshot motorbike = session.motorbike();
        return new EngineHoursContribution(session.id(), session.riderId(), motorbike.motorbikeId(), motorbike.displayName(),
            session.startedAt(), millis, origin);
    }
}
