package com.ridei.sessions.domain.model;

/** Estat del processament (D2, C§1.8). {@code REPROCESSING} mostra els resultats anteriors. */
public enum ProcessingState {
    PROCESSED, PENDING, REPROCESSING
}
