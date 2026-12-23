package com.ridei.sessions.domain.model;

import java.util.UUID;

/** Pista del catàleg ({@code ridei-circuits}); només l'id, sense FK entre bases de dades. */
public record TrackId(UUID value) {

    public TrackId {
        if (value == null) throw new IllegalArgumentException("Track id is required");
    }

    public static TrackId of(String value) {
        return new TrackId(UUID.fromString(value));
    }

    public static TrackId of(UUID value) {
        return new TrackId(value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
