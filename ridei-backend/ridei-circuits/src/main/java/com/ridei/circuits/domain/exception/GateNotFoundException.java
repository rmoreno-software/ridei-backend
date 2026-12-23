package com.ridei.circuits.domain.exception;

/** 404 GATE_NOT_FOUND: acció sobre una porta que no existeix. */
public class GateNotFoundException extends RuntimeException {
    public GateNotFoundException() {
        super("The track has no gate");
    }
}
