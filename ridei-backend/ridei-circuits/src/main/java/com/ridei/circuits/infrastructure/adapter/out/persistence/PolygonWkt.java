package com.ridei.circuits.infrastructure.adapter.out.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import com.ridei.circuits.domain.model.GeoPoint;
import com.ridei.circuits.domain.model.GeoPolygon;

/**
 * Conversió entre {@link GeoPolygon} i les columnes {@code geometry(Polygon, 4326)} (perímetre,
 * paddock, àrees), llegides i escrites com a WKT ({@code longitud latitud}), igual que
 * {@link LayoutGeometryWkt}. El WKT tanca l'anell repetint el primer punt; el domini no.
 */
final class PolygonWkt {

    private static final String PREFIX = "POLYGON((";

    private PolygonWkt() {
    }

    static String toWkt(GeoPolygon polygon) {
        if (polygon == null) return null;
        List<GeoPoint> closed = new ArrayList<>(polygon.points());
        closed.add(closed.get(0));
        return closed.stream()
            .map(point -> String.format(Locale.ROOT, "%.6f %.6f", point.longitude(), point.latitude()))
            .collect(Collectors.joining(",", PREFIX, "))"));
    }

    static GeoPolygon fromWkt(String wkt) {
        if (wkt == null) return null;
        String text = wkt.trim();
        if (!text.toUpperCase(Locale.ROOT).startsWith(PREFIX) || !text.endsWith("))") || text.contains("),(")) {
            throw new IllegalStateException("Unexpected polygon geometry: " + text);
        }
        List<GeoPoint> points = new ArrayList<>();
        for (String pair : text.substring(PREFIX.length(), text.length() - 2).split(",")) {
            String[] lonLat = pair.trim().split("\\s+");
            points.add(GeoPoint.of(Double.parseDouble(lonLat[1]), Double.parseDouble(lonLat[0])));
        }
        points.remove(points.size() - 1); // punt de tancament
        return GeoPolygon.reconstitute(points);
    }
}
