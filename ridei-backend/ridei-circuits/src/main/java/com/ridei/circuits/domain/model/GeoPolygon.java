package com.ridei.circuits.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;

/**
 * Polígon del catàleg (perímetre, paddock, àrea de pista; convencions del contracte): anell
 * tancat <b>sense</b> repetir el primer punt al final, de 3 a 500 punts, simple (sense
 * autointerseccions) i amb àrea. Els punts es guarden arrodonits a 6 decimals (~0,1 m), com la
 * meta dels traçats, perquè el que torna una escriptura coincideixi amb el que es llegeix.
 *
 * <p>La geometria es calcula amb JTS (pla D4) directament sobre longitud/latitud: per a recintes
 * de pocs quilòmetres, la topologia (contenir, retallar) és la mateixa que en un pla projectat, i
 * només es comparen àrees entre elles.
 */
public final class GeoPolygon {

    public static final int MIN_POINTS = 3;
    public static final int MAX_POINTS = 500;
    /**
     * Límit dels polígons derivats: un retall pot sumar els vèrtexs de tots dos polígons, i un
     * polígon retallat es pot tornar a retallar. El límit de 500 és només de l'entrada.
     */
    private static final int DERIVED_MAX_POINTS = 10_000;

    private static final GeometryFactory GEOMETRY = new GeometryFactory();

    private final List<GeoPoint> points;
    private final Polygon polygon;

    private GeoPolygon(List<GeoPoint> points, int maxPoints) {
        if (points == null || points.size() < MIN_POINTS || points.size() > maxPoints) {
            throw new IllegalArgumentException("A polygon needs between " + MIN_POINTS + " and " + MAX_POINTS + " points");
        }
        List<GeoPoint> rounded = points.stream().map(GeoPoint::roundedToMicrodegrees).toList();
        if (rounded.get(0).equals(rounded.get(rounded.size() - 1))) {
            throw new IllegalArgumentException("The polygon ring must not repeat its first point at the end");
        }
        Polygon candidate;
        try {
            candidate = GEOMETRY.createPolygon(ring(rounded));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid polygon", e);
        }
        if (!candidate.isValid() || candidate.getArea() <= 0) {
            throw new IllegalArgumentException("The polygon must be simple (no self-intersections) and have an area");
        }
        this.points = List.copyOf(rounded);
        this.polygon = candidate;
    }

    public static GeoPolygon of(List<GeoPoint> points) {
        return new GeoPolygon(points, MAX_POINTS);
    }

    /** Polígon desat (pot ser el resultat d'un retall, amb més de 500 punts). */
    public static GeoPolygon reconstitute(List<GeoPoint> points) {
        return new GeoPolygon(points, DERIVED_MAX_POINTS);
    }

    /** Punts en ordre, sense repetir el primer. */
    public List<GeoPoint> points() {
        return points;
    }

    /** El polígon {@code other} queda sencer dins d'aquest (vora inclosa). */
    public boolean contains(GeoPolygon other) {
        return polygon.covers(other.polygon);
    }

    public boolean contains(GeoPoint point) {
        return polygon.covers(GEOMETRY.createPoint(coordinate(point)));
    }

    /** El segment {@code [a, b]} queda sencer dins (vora inclosa). */
    public boolean containsSegment(GeoPoint a, GeoPoint b) {
        LineString segment = GEOMETRY.createLineString(new Coordinate[] {coordinate(a), coordinate(b)});
        return polygon.covers(segment);
    }

    /**
     * Retall per la vora de {@code perimeter} (R85): {@code INSIDE} si hi queda sencer,
     * {@code OUTSIDE} si en queda tot fora, i si no, {@code CLIPPED} amb la part de dins. Si el
     * retall dona diverses parts, es queda la més gran (pla D4).
     */
    public ClipResult clipTo(GeoPolygon perimeter) {
        if (perimeter.contains(this)) return ClipResult.inside();
        Geometry intersection = polygon.intersection(perimeter.polygon);
        List<Polygon> parts = new ArrayList<>();
        for (int i = 0; i < intersection.getNumGeometries(); i++) {
            if (intersection.getGeometryN(i) instanceof Polygon part && part.getArea() > 0) parts.add(part);
        }
        if (parts.isEmpty()) return ClipResult.outside();
        Polygon largest = Collections.max(parts, Comparator.comparingDouble(Polygon::getArea));
        try {
            return ClipResult.clipped(fromJts(largest));
        } catch (IllegalArgumentException degenerate) {
            // Una engruna que, arrodonida a 0,1 m, ja no és un polígon: a efectes pràctics, fora.
            return ClipResult.outside();
        }
    }

    private static GeoPolygon fromJts(Polygon polygon) {
        Coordinate[] ring = polygon.getExteriorRing().getCoordinates();
        List<GeoPoint> points = new ArrayList<>();
        for (int i = 0; i < ring.length - 1; i++) points.add(GeoPoint.of(ring[i].y, ring[i].x));
        return new GeoPolygon(points, DERIVED_MAX_POINTS);
    }

    private static LinearRing ring(List<GeoPoint> points) {
        Coordinate[] coordinates = new Coordinate[points.size() + 1];
        for (int i = 0; i < points.size(); i++) coordinates[i] = coordinate(points.get(i));
        coordinates[points.size()] = coordinates[0];
        return GEOMETRY.createLinearRing(coordinates);
    }

    private static Coordinate coordinate(GeoPoint point) {
        return new Coordinate(point.longitude(), point.latitude());
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof GeoPolygon that && points.equals(that.points);
    }

    @Override
    public int hashCode() {
        return points.hashCode();
    }

    @Override
    public String toString() {
        return "GeoPolygon" + points;
    }

    /** Resultat de {@link #clipTo}. {@code polygon} només amb {@code CLIPPED}. */
    public record ClipResult(Kind kind, GeoPolygon polygon) {

        public enum Kind { INSIDE, CLIPPED, OUTSIDE }

        static ClipResult inside() {
            return new ClipResult(Kind.INSIDE, null);
        }

        static ClipResult outside() {
            return new ClipResult(Kind.OUTSIDE, null);
        }

        static ClipResult clipped(GeoPolygon polygon) {
            return new ClipResult(Kind.CLIPPED, polygon);
        }
    }
}
