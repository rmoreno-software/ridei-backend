package com.ridei.sessions.domain.exception;

/** Ideal, corbes, comparació o traça d'una sessió sense model {@code LAYOUT}: 422 {@code NOT_AVAILABLE_FOR_TIMING_MODEL}. */
public class NotAvailableForTimingModelException extends RuntimeException {
    public NotAvailableForTimingModelException() {
        super("Not available for this session's timing model");
    }
}
