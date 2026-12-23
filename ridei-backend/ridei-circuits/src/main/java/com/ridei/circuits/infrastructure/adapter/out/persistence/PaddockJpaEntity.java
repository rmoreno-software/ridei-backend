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

/**
 * Paddock d'un recinte (R5). L'esborra l'administrador (C§1.2); el que queda fora d'un perímetre
 * s'arxiva i es pot recuperar (R85). {@code created_at} el posa la BD.
 */
@Entity
@Table(name = "venue_paddock")
@Getter
@Setter
@NoArgsConstructor
public class PaddockJpaEntity {

    @Id
    @Column(updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    private VenueJpaEntity venue;

    @Column(nullable = false, columnDefinition = "geometry(Polygon,4326)")
    @ColumnTransformer(read = "ST_AsText(polygon, 6)", write = "ST_GeomFromText(?, 4326)")
    private String polygon;

    @Column(name = "archived_at")
    private Instant archivedAt;

    static PaddockJpaEntity fromDomain(SitePolygon paddock, VenueJpaEntity venue) {
        PaddockJpaEntity entity = new PaddockJpaEntity();
        entity.id = paddock.getId().value();
        entity.venue = venue;
        entity.polygon = PolygonWkt.toWkt(paddock.getPolygon());
        entity.archivedAt = paddock.getArchivedAt();
        return entity;
    }

    SitePolygon toDomain() {
        return SitePolygon.reconstitute(new SiteElementId(id), PolygonWkt.fromWkt(polygon), archivedAt);
    }
}
