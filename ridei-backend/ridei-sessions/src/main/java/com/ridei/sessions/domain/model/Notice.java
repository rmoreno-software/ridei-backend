package com.ridei.sessions.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Avís dins de l'app (C§1.12): es mostra un sol cop i el pilot el marca com a llegit.
 *
 * @param layoutId només a {@code LAYOUTS_AVAILABLE}: el traçat creat, per no repetir l'avís (R93)
 */
public record Notice(UUID id, RiderId riderId, NoticeType type, List<SessionId> sessionIds, LayoutId layoutId,
                     Instant createdAt, Instant acknowledgedAt) {

    public Notice {
        if (id == null || riderId == null || type == null || createdAt == null) throw new IllegalArgumentException("Notice fields are required");
        sessionIds = sessionIds == null ? List.of() : List.copyOf(sessionIds);
        if (sessionIds.isEmpty()) throw new IllegalArgumentException("A notice needs its sessions");
        if ((type == NoticeType.LAYOUTS_AVAILABLE) != (layoutId != null)) {
            throw new IllegalArgumentException("Only a layouts-available notice has a layout");
        }
    }

    public static Notice of(RiderId riderId, NoticeType type, List<SessionId> sessionIds, Instant now) {
        return new Notice(UUID.randomUUID(), riderId, type, sessionIds, null, now, null);
    }

    public static Notice layoutsAvailable(RiderId riderId, LayoutId layoutId, List<SessionId> sessionIds, Instant now) {
        return new Notice(UUID.randomUUID(), riderId, NoticeType.LAYOUTS_AVAILABLE, sessionIds, layoutId, now, null);
    }

    public boolean isOwnedBy(RiderId rider) {
        return riderId.equals(rider);
    }

    /** Idempotent: un avís ja llegit es queda amb la primera data. */
    public Notice acknowledged(Instant now) {
        return acknowledgedAt != null ? this : new Notice(id, riderId, type, sessionIds, layoutId, createdAt, now);
    }
}
