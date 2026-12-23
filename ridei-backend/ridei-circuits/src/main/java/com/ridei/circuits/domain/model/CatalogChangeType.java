package com.ridei.circuits.domain.model;

/** Tipus d'entrada del registre de canvis del catàleg (C§1.4). */
public enum CatalogChangeType {
    GATE_CREATED,
    GATE_MOVED,
    GATE_FLIPPED,
    GATE_DELETED,
    GATE_ARCHIVED,
    GATE_RESTORED,
    GATE_VERIFIED,
    PERIMETER_CHANGED,
    GATE_PROPOSALS_CHANGED,
    TRACK_DISCIPLINE_CHANGED,
    PADDOCK_CHANGED,
    TRACK_AREA_CHANGED,
    LAYOUT_CREATED,
    LAYOUT_GEOMETRY_CHANGED,
    LAYOUT_MERGED,
    TRACK_MERGED,
    VENUE_MERGED
}
