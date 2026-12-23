package com.ridei.circuits.domain.model;

/**
 * Tipus de pista (R1). El decideix el catàleg en crear-la ({@link Venue#addTrack}) i no canvia
 * amb la disciplina (I12): canviar-lo és de la feature d'administració (R2, R82).
 */
public enum TrackType {
    /** Circuit amb traçats i meta: les voltes es cronometren per traçat. */
    CLOSED_CIRCUIT,
    /** Xarxa de corriols (enduro): sense traçats (R3); les voltes van de porta a porta (R26). */
    TRAIL_NETWORK;

    /** Tipus per defecte d'una pista nova (C§1.1): enduro sense traçat → xarxa; la resta, circuit tancat. */
    public static TrackType forNewTrack(Discipline discipline, boolean withLayout) {
        return discipline == Discipline.ENDURO && !withLayout ? TRAIL_NETWORK : CLOSED_CIRCUIT;
    }
}
