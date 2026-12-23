package com.ridei.sessions.domain.model;

import java.util.List;

import com.ridei.sessions.domain.model.PlanarProjection.Vector;

/**
 * Polígon simple (perímetre, paddock o àrea d'una pista), tractat en un pla local (pla §0.8): a
 * l'escala d'un recinte l'error de la projecció és negligible. Sense llibreries.
 */
public final class Polygon {

    private final List<GeoPoint> vertices;
    private final PlanarProjection projection;
    private final Vector[] ring;

    private Polygon(List<GeoPoint> vertices) {
        this.vertices = List.copyOf(vertices);
        this.projection = PlanarProjection.around(vertices.get(0));
        this.ring = vertices.stream().map(projection::toPlane).toArray(Vector[]::new);
    }

    /** Vèrtexs sense repetir el primer al final (si es repeteix, es treu). */
    public static Polygon of(List<GeoPoint> vertices) {
        if (vertices == null || vertices.size() < 3) throw new IllegalArgumentException("A polygon needs at least 3 vertices");
        List<GeoPoint> open = vertices.get(0).equals(vertices.get(vertices.size() - 1))
            ? vertices.subList(0, vertices.size() - 1) : vertices;
        if (open.size() < 3) throw new IllegalArgumentException("A polygon needs at least 3 vertices");
        return new Polygon(open);
    }

    public List<GeoPoint> vertices() {
        return vertices;
    }

    public boolean contains(GeoPoint point) {
        return contains(projection.toPlane(point));
    }

    /** Distància a la vora, en metres (positiva dins i fora). */
    public double distanceToBoundaryMeters(GeoPoint point) {
        Vector p = projection.toPlane(point);
        double best = Double.MAX_VALUE;
        for (int i = 0; i < ring.length; i++) {
            best = Math.min(best, distanceToSegment(p, ring[i], ring[(i + 1) % ring.length]));
        }
        return best;
    }

    /** Distància amb signe: positiva dins, negativa fora. */
    public double signedDistanceMeters(GeoPoint point) {
        double d = distanceToBoundaryMeters(point);
        return contains(point) ? d : -d;
    }

    private boolean contains(Vector p) {
        boolean inside = false;
        for (int i = 0, j = ring.length - 1; i < ring.length; j = i++) {
            Vector a = ring[i], b = ring[j];
            if ((a.y() > p.y()) != (b.y() > p.y())
                && p.x() < (b.x() - a.x()) * (p.y() - a.y()) / (b.y() - a.y()) + a.x()) {
                inside = !inside;
            }
        }
        return inside;
    }

    public static double distanceToSegment(Vector p, Vector a, Vector b) {
        Vector ab = b.minus(a);
        double len2 = ab.x() * ab.x() + ab.y() * ab.y();
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((p.x() - a.x()) * ab.x() + (p.y() - a.y()) * ab.y()) / len2));
        return p.minus(a.plus(ab.times(t))).length();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Polygon other && vertices.equals(other.vertices);
    }

    @Override
    public int hashCode() {
        return vertices.hashCode();
    }
}
