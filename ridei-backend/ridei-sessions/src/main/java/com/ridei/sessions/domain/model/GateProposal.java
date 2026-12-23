package com.ridei.sessions.domain.model;

import java.util.List;

/**
 * Proposta de porta d'una sessió de xarxa (R7, R8): {@code [esquerra, dreta]} en el sentit majoritari.
 * {@code discardedByMe} es calcula en llegir (C§1.8).
 */
public record GateProposal(GeoPoint left, GeoPoint right, int crossingCount, int lapCount) {

    public GateProposal {
        if (left == null || right == null) throw new IllegalArgumentException("Gate proposal line is required");
        if (crossingCount < 0 || lapCount < 0) throw new IllegalArgumentException("Counts cannot be negative");
    }

    public List<GeoPoint> line() {
        return List.of(left, right);
    }
}
