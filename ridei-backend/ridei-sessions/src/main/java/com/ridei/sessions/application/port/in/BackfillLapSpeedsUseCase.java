package com.ridei.sessions.application.port.in;

import java.util.List;

import com.ridei.sessions.domain.model.SessionId;

/**
 * Rellena la velocidad mínima y máxima de las vueltas guardadas antes de calcularla, sin
 * cambiar los tiempos. Se ejecuta al arrancar; cada sesión va en su propia transacción.
 */
public interface BackfillLapSpeedsUseCase {

    /** Sesiones con alguna vuelta sin velocidad. */
    List<SessionId> pending();

    /** Rellena una; {@code false} si ya no hacía falta o no tiene telemetría. */
    boolean backfill(SessionId sessionId);
}
