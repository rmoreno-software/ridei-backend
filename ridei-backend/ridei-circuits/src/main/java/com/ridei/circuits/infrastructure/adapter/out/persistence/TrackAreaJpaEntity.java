package com.ridei.circuits.infrastructure.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.ColumnTransformer;

import com.ridei.circuits.domain.model.SiteElementId;
import com.ridei.circuits.domain.model.SitePolygon;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Àrea d'una pista (R56). L'esborra l'administrador (C§1.2); la que queda fora d'un perímetre s'arxiva (R85). */
@Entity
@Table(name = "track_area")
@Getter
@Setter
@NoArgsConstructor
public class TrackAreaJpaEntity {

    @Id
    @Column(updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "track_id", nullable = false)
    private TrackJpaEntity track;

    @Column(nullable = false, columnDefinition = "geometry(Polygon,4326)")
    @ColumnTransformer(read = "ST_AsText(polygon, 6)", write = "ST_GeomFromText(?, 4326)")
    private String polygon;

    @Column(name = "archived_at")
    private Instant archivedAt;

    static TrackAreaJpaEntity fromDomain(SitePolygon area, TrackJpaEntity track) {
        TrackAreaJpaEntity entity = new TrackAreaJpaEntity();
        entity.id = area.getId().value();
        entity.track = track;
        entity.polygon = PolygonWkt.toWkt(area.getPolygon());
        entity.archivedAt = area.getArchivedAt();
        return entity;
    }

    SitePolygon toDomain() {
        return SitePolygon.reconstitute(new SiteElementId(id), PolygonWkt.fromWkt(polygon), archivedAt);
    }
}
