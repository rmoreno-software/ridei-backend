package com.ridei.sessions.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Un creuament d'una porta en una sessió, desat per al sentit majoritari (R88). */
public record GateCrossingRecord(SessionId sessionId, RiderId riderId, TrackId trackId, UUID gateId, Instant crossedAt, LapDirection direction) {

    public GateCrossingRecord {
        if (sessionId == null || riderId == null || trackId == null || gateId == null || crossedAt == null || direction == null) {
            throw new IllegalArgumentException("Every gate crossing field is required");
        }
    }
}
