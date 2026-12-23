package com.ridei.sessions.domain.model;

/** Recinte del catàleg, tal com es mostra a la sessió: {@code {id, name}} (C§1.8). */
public record VenueRef(VenueId id, String name) {

    public VenueRef {
        if (id == null) throw new IllegalArgumentException("Venue id is required");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Venue name is required");
    }
}
