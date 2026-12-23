package com.ridei.sessions.domain.model;

import java.time.Instant;
import java.util.Locale;

/**
 * Proposta de porta descartada per un pilot (R57, R58). Idempotent per pilot, pista, proposta i
 * motiu. Mentre dura, les propostes d'aquest pilot eviten la zona.
 */
public record GateDiscard(TrackId trackId, RiderId riderId, GeoPoint left, GeoPoint right, GateDiscardReason reason, Instant discardedAt) {

    public GateDiscard {
        if (trackId == null || riderId == null || left == null || right == null || reason == null || discardedAt == null) {
            throw new IllegalArgumentException("Every gate discard field is required");
        }
    }

    /** Identifica la proposta: la mateixa línia, arrodonida a ~1 cm, és la mateixa proposta. */
    public String proposalKey() {
        return key(left, right);
    }

    public static String key(GeoPoint left, GeoPoint right) {
        return String.format(Locale.ROOT, "%.7f,%.7f;%.7f,%.7f", left.latitude(), left.longitude(), right.latitude(), right.longitude());
    }

    public GeoPoint center() {
        return GeoPoint.of((left.latitude() + right.latitude()) / 2, (left.longitude() + right.longitude()) / 2);
    }

    /** Encara evita la zona (R57: dura {@code gateDiscardDays} ⚙). */
    public boolean isActive(Instant now, ProcessingSettings settings) {
        return discardedAt.plus(java.time.Duration.ofDays(settings.gateDiscardDays())).isAfter(now);
    }
}
