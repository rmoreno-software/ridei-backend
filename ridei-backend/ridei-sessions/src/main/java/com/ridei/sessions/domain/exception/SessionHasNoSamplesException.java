package com.ridei.sessions.domain.exception;

/** La sesión no tiene muestras guardadas: no se puede recalcular ni sacar sus trazas (R27). */
public class SessionHasNoSamplesException extends RuntimeException {
    public SessionHasNoSamplesException() {
        super("Session has no stored samples");
    }
}
