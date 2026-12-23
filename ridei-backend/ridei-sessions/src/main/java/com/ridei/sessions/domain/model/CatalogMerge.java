package com.ridei.sessions.domain.model;

/**
 * Element del catàleg que es queda després d'una fusió de pistes o de traçats (C§1.4,
 * {@code target}). Circuits no mostra els elements fusionats; sessions els segueix amb això
 * (C§1.7, pas 0; R89).
 *
 * @param layoutId només en una fusió de traçats
 */
public record CatalogMerge(VenueId venueId, TrackId trackId, LayoutId layoutId) {

    public CatalogMerge {
        if (venueId == null || trackId == null) throw new IllegalArgumentException("Merge target venue and track are required");
    }
}
