package com.ridei.sessions.domain.service;

import com.ridei.sessions.domain.model.GeoPoint;

/**
 * Interval aturat detectat a la traça (o una pausa), amb el centroide de les seves mostres;
 * {@code centroid} és {@code null} en una pausa sense mostres.
 */
public record StopInterval(long fromMillis, long toMillis, GeoPoint centroid) {

    public StopInterval {
        if (toMillis < fromMillis) throw new IllegalArgumentException("A stop cannot end before it starts");
    }

    public long durationMillis() {
        return toMillis - fromMillis;
    }

    public boolean overlaps(long from, long to) {
        return fromMillis <= to && toMillis >= from;
    }

    /** La part de {@code [from, to]} que cau dins de la parada. */
    public long overlapMillis(long from, long to) {
        return Math.max(0, Math.min(to, toMillis) - Math.max(from, fromMillis));
    }

    public boolean contains(long timeMillis) {
        return timeMillis >= fromMillis && timeMillis <= toMillis;
    }
}
