package com.ridei.circuits.domain.model;

import java.time.Instant;

/**
 * Paddock d'un recinte (R5) o àrea d'una pista (R56): un polígon amb identificador propi.
 * {@code archivedAt} no nul = arxivat per un perímetre que l'ha deixat fora (R85); no surt a les
 * respostes i es pot recuperar amb el mateix id.
 */
public final class SitePolygon {

    private final SiteElementId id;
    private GeoPolygon polygon;
    private Instant archivedAt;

    private SitePolygon(SiteElementId id, GeoPolygon polygon, Instant archivedAt) {
        if (id == null || polygon == null) throw new IllegalArgumentException("Id and polygon are required");
        this.id = id;
        this.polygon = polygon;
        this.archivedAt = archivedAt;
    }

    static SitePolygon create(GeoPolygon polygon) {
        return new SitePolygon(SiteElementId.newId(), polygon, null);
    }

    public static SitePolygon reconstitute(SiteElementId id, GeoPolygon polygon, Instant archivedAt) {
        return new SitePolygon(id, polygon, archivedAt);
    }

    void reshape(GeoPolygon polygon) {
        this.polygon = polygon;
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

    public GeoPolygon getPolygon() {
        return polygon;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }
}
