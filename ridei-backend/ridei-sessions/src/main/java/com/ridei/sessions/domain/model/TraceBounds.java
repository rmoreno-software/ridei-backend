package com.ridei.sessions.domain.model;

/** Requadre de la traça (lat/lon mín/màx), per trobar les sessions que toca un perímetre nou (R91). */
public record TraceBounds(double minLatitude, double minLongitude, double maxLatitude, double maxLongitude) {

    public TraceBounds {
        if (minLatitude > maxLatitude || minLongitude > maxLongitude) {
            throw new IllegalArgumentException("Trace bounds must have min <= max");
        }
    }

    /** {@code null} si la telemetria no té cap mostra. */
    /** Requadre d'un polígon (R91: sessions sense recinte que el poden tocar). */
    public static TraceBounds of(Polygon polygon) {
        double minLat = Double.MAX_VALUE, minLon = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE, maxLon = -Double.MAX_VALUE;
        for (GeoPoint p : polygon.vertices()) {
            minLat = Math.min(minLat, p.latitude());
            minLon = Math.min(minLon, p.longitude());
            maxLat = Math.max(maxLat, p.latitude());
            maxLon = Math.max(maxLon, p.longitude());
        }
        return new TraceBounds(minLat, minLon, maxLat, maxLon);
    }

    public static TraceBounds of(Telemetry telemetry) {
        if (telemetry == null || telemetry.samples().isEmpty()) return null;
        double minLat = Double.MAX_VALUE, minLon = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE, maxLon = -Double.MAX_VALUE;
        for (TelemetrySample s : telemetry.samples()) {
            minLat = Math.min(minLat, s.position().latitude());
            minLon = Math.min(minLon, s.position().longitude());
            maxLat = Math.max(maxLat, s.position().latitude());
            maxLon = Math.max(maxLon, s.position().longitude());
        }
        return new TraceBounds(minLat, minLon, maxLat, maxLon);
    }
}
