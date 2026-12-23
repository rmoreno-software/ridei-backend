package com.ridei.sessions.domain.model;

/**
 * Fins on ha triat o corregit el pilot l'associació (R89). Fixar un nivell fixa també tots els de
 * sobre: l'ordre de l'enum és el de la jerarquia.
 */
public enum FixedLevel {
    NONE, VENUE, TRACK, LAYOUT;

    public boolean fixes(FixedLevel level) {
        return level != NONE && compareTo(level) >= 0;
    }

    public static FixedLevel lowest(FixedLevel a, FixedLevel b) {
        return a.compareTo(b) <= 0 ? a : b;
    }
}
