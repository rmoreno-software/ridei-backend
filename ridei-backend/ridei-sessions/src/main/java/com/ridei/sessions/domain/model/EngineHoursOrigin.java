package com.ridei.sessions.domain.model;

/** Origen d'una aportació d'hores de motor (R50, R81). */
public enum EngineHoursOrigin {
    /** Temps en moviment calculat amb les mostres. */
    MEASURED,
    /** Durada d'una sessió sense traça (R81). */
    ESTIMATED
}
