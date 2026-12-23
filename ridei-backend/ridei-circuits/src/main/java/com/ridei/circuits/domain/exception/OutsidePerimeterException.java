package com.ridei.circuits.domain.exception;

/** 400 OUTSIDE_PERIMETER: paddock, àrea o porta fora del perímetre (R5, R56). */
public class OutsidePerimeterException extends RuntimeException {
    public OutsidePerimeterException(String message) {
        super(message);
    }
}
