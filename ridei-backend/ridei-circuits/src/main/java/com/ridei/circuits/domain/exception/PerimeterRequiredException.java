package com.ridei.circuits.domain.exception;

/** 422 PERIMETER_REQUIRED: paddock o àrea en un recinte sense perímetre (R5). */
public class PerimeterRequiredException extends RuntimeException {
    public PerimeterRequiredException() {
        super("The venue has no perimeter: draw it first");
    }
}
