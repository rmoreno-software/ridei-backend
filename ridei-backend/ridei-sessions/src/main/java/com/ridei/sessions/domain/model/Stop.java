package com.ridei.sessions.domain.model;

import java.time.Instant;

/**
 * Parada (R21–R23).
 *
 * @param inPaddock només en pistes {@code TRAIL_NETWORK} (R23); si no, {@code null}
 */
public record Stop(Instant startedAt, long durationMillis, StopKind kind, Boolean inPaddock) {

    public Stop {
        if (startedAt == null || kind == null) throw new IllegalArgumentException("Stop start and kind are required");
        if (durationMillis <= 0) throw new IllegalArgumentException("Stop duration must be positive");
    }

    public Instant endedAt() {
        return startedAt.plusMillis(durationMillis);
    }
}
