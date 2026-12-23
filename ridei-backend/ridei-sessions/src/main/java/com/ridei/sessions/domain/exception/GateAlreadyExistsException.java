package com.ridei.sessions.domain.exception;

/** La pista ja té porta (R6, END-45): 409 {@code GATE_ALREADY_EXISTS}. */
public class GateAlreadyExistsException extends RuntimeException {
    public GateAlreadyExistsException() {
        super("The track already has a gate");
    }
}
