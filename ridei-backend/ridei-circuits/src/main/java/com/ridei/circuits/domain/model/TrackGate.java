package com.ridei.circuits.domain.model;

import java.time.Instant;

/**
 * Porta d'una pista TRAIL_NETWORK (R6). Una porta esborrada (R60) desapareix; una que un perímetre
 * deixa fora s'arxiva ({@code archivedAt}) i es pot recuperar amb el mateix id (R85).
 */
public final class TrackGate {

    private final SiteElementId id;
    private GateLine line;
    private GateStatus status;
    private final Instant createdAt;
    private Instant archivedAt;

    private TrackGate(SiteElementId id, GateLine line, GateStatus status, Instant createdAt, Instant archivedAt) {
        if (id == null || line == null || status == null || createdAt == null) {
            throw new IllegalArgumentException("Gate id, line, status and creation date are required");
        }
        this.id = id;
        this.line = line;
        this.status = status;
        this.createdAt = createdAt;
        this.archivedAt = archivedAt;
    }

    static TrackGate create(GateLine line, GateStatus status, Instant now) {
        return new TrackGate(SiteElementId.newId(), line, status, now, null);
    }

    public static TrackGate reconstitute(SiteElementId id, GateLine line, GateStatus status, Instant createdAt, Instant archivedAt) {
        return new TrackGate(id, line, status, createdAt, archivedAt);
    }

    void move(GateLine line) {
        this.line = line;
        this.status = GateStatus.VERIFIED;
    }

    void flip() {
        this.line = line.flipped();
        this.status = GateStatus.VERIFIED;
    }

    void verify() {
        this.status = GateStatus.VERIFIED;
    }

    void archive(Instant now) {
        archivedAt = now;
    }

    void restore() {
        archivedAt = null;
    }

    public boolean isActive() {
        return archivedAt == null;
    }

    public SiteElementId getId() {
        return id;
    }

    public GateLine getLine() {
        return line;
    }

    public GateStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }
}
