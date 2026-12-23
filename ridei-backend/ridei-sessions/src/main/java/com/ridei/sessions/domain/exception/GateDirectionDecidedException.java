package com.ridei.sessions.domain.exception;

/** {@code AS_SENT} amb sentit majoritari (R88): 422 {@code GATE_DIRECTION_DECIDED}. */
public class GateDirectionDecidedException extends RuntimeException {
    public GateDirectionDecidedException() {
        super("The gate direction is decided by the rider's crossings");
    }
}
