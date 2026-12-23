package com.ridei.sessions.domain.model;

/** Pista del catàleg, tal com es mostra a la sessió: {@code {id, name, discipline, type}} (C§1.8). */
public record TrackRef(TrackId id, String name, String discipline, TrackType type) {

    public TrackRef {
        if (id == null) throw new IllegalArgumentException("Track id is required");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Track name is required");
        if (type == null) type = TrackType.CLOSED_CIRCUIT;
    }

    public boolean isTrailNetwork() {
        return type == TrackType.TRAIL_NETWORK;
    }
}
