package com.ridei.sessions.domain.model;

import java.time.Instant;

/**
 * Entrada del registre de canvis de circuits (C§1.4). Els ids són els de l'element afectat (en una
 * fusió, els de l'origen); {@code target} només a les fusions.
 */
public record CatalogChange(
    long seq, CatalogChangeType type, VenueId venueId, TrackId trackId, LayoutId layoutId, Target target, Instant occurredAt
) {
    public CatalogChange {
        if (type == null) throw new IllegalArgumentException("Change type is required");
    }

    /** Element que es queda en una fusió: el recinte sempre; la pista i el traçat, segons el tipus. */
    public record Target(VenueId venueId, TrackId trackId, LayoutId layoutId) {
        public Target {
            if (venueId == null) throw new IllegalArgumentException("Merge target venue is required");
        }

        public CatalogMerge asMerge() {
            return new CatalogMerge(venueId, trackId, layoutId);
        }
    }
}
