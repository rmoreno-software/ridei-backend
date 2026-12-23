package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;

import com.ridei.circuits.domain.model.GateLine;
import com.ridei.circuits.domain.model.GeoPolygon;

/** Conversió entre el {@code Polygon} del contracte (llista de punts, C§2.1) i el domini. */
final class PolygonDTOs {

    private PolygonDTOs() {
    }

    static List<PathPointDTO> points(GeoPolygon polygon) {
        return polygon == null ? null : polygon.points().stream().map(PathPointDTO::fromDomain).toList();
    }

    /** Les regles de les convencions (3–500 punts, simple, sense repetir el primer) les aplica el domini: 400. */
    static GeoPolygon polygon(List<PathPointDTO> points) {
        return GeoPolygon.of(points.stream().map(PathPointDTO::toDomain).toList());
    }

    static GateLine line(List<PathPointDTO> points) {
        return GateLine.of(points.get(0).toDomain(), points.get(1).toDomain());
    }
}
