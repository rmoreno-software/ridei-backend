package com.ridei.sessions.domain.exception;

/** Acció de porta fora d'una pista {@code TRAIL_NETWORK}: 422 {@code NOT_A_TRAIL_NETWORK}. */
public class NotATrailNetworkException extends RuntimeException {
    public NotATrailNetworkException() {
        super("The session is not on a trail network");
    }
}
