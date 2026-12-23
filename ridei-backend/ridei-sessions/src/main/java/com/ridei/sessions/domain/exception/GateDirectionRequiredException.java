package com.ridei.sessions.domain.exception;

/** {@code MAJORITY} sense sentit majoritari (R88): 422 {@code GATE_DIRECTION_REQUIRED}. */
public class GateDirectionRequiredException extends RuntimeException {
    public GateDirectionRequiredException() {
        super("The gate direction must be chosen");
    }
}
