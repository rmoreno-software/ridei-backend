package com.ridei.circuits.domain.exception;

/** 409 GATE_ALREADY_EXISTS: la pista ja té porta (R6, END-45, END-89). */
public class GateAlreadyExistsException extends RuntimeException {
    public GateAlreadyExistsException() {
        super("The track already has a gate");
    }
}
