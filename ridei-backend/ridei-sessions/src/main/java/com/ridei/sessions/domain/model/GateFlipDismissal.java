package com.ridei.sessions.domain.model;

import java.time.Instant;
import java.util.UUID;

/** L'administrador ha desestimat l'avís de girar la porta (D8, C§1.13). */
public record GateFlipDismissal(TrackId trackId, UUID gateId, Instant dismissedAt) {

    public GateFlipDismissal {
        if (trackId == null || gateId == null || dismissedAt == null) throw new IllegalArgumentException("Every dismissal field is required");
    }
}
