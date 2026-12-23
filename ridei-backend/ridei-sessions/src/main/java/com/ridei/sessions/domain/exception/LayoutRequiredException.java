package com.ridei.sessions.domain.exception;

/** Falta el traçat en un circuit tancat amb traçats: 422 {@code LAYOUT_REQUIRED}. */
public class LayoutRequiredException extends RuntimeException {
    public LayoutRequiredException() {
        super("A layout is required on this track");
    }
}
