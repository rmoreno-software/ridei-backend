package com.ridei.circuits.infrastructure.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import com.ridei.circuits.domain.model.GateLine;
import com.ridei.circuits.domain.model.GateStatus;
import com.ridei.circuits.domain.model.GeoPoint;
import com.ridei.circuits.domain.model.SiteElementId;
import com.ridei.circuits.domain.model.TrackGate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Porta d'una pista {@code TRAIL_NETWORK} (R6): {@code [left, right]} mirant en el sentit de la
 * porta. Una porta esborrada (R60) desapareix de la taula ({@code orphanRemoval} a
 * {@link TrackJpaEntity}); una que queda fora del perímetre s'arxiva.
 */
@Entity
@Table(name = "track_gate")
@Getter
@Setter
@NoArgsConstructor
public class TrackGateJpaEntity {

    @Id
    @Column(updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "track_id", nullable = false)
    private TrackJpaEntity track;

    @Column(name = "left_lat", nullable = false)
    private double leftLat;

    @Column(name = "left_lon", nullable = false)
    private double leftLon;

    @Column(name = "right_lat", nullable = false)
    private double rightLat;

    @Column(name = "right_lon", nullable = false)
    private double rightLon;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GateStatus status;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    static TrackGateJpaEntity fromDomain(TrackGate gate, TrackJpaEntity track) {
        TrackGateJpaEntity entity = new TrackGateJpaEntity();
        entity.id = gate.getId().value();
        entity.track = track;
        entity.leftLat = gate.getLine().left().latitude();
        entity.leftLon = gate.getLine().left().longitude();
        entity.rightLat = gate.getLine().right().latitude();
        entity.rightLon = gate.getLine().right().longitude();
        entity.status = gate.getStatus();
        entity.archivedAt = gate.getArchivedAt();
        entity.createdAt = gate.getCreatedAt();
        return entity;
    }

    TrackGate toDomain() {
        GateLine line = GateLine.of(GeoPoint.of(leftLat, leftLon), GeoPoint.of(rightLat, rightLon));
        return TrackGate.reconstitute(new SiteElementId(id), line, status, createdAt, archivedAt);
    }
}
