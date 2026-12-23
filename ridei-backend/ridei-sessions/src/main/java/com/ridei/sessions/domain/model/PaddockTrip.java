package com.ridei.sessions.domain.model;

import java.time.Instant;

/** Anada al paddock (R26): no és volta. */
public record PaddockTrip(Instant startedAt, long durationMillis) {

    public PaddockTrip {
        if (startedAt == null || durationMillis <= 0) throw new IllegalArgumentException("Paddock trip start and duration are required");
    }
}
