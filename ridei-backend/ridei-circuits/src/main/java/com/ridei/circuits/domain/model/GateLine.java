package com.ridei.circuits.domain.model;

/**
 * Línia de la porta d'una pista TRAIL_NETWORK (R6, convencions del contracte):
 * {@code [left, right]} mirant en el sentit de la porta, com la meta d'un traçat. Girar la porta
 * és intercanviar els dos punts. De 2 a 100 m.
 */
public record GateLine(GeoPoint left, GeoPoint right) {

    public static final double MIN_WIDTH_METERS = 2;
    public static final double MAX_WIDTH_METERS = 100;

    public GateLine {
        if (left == null || right == null) throw new IllegalArgumentException("A gate line needs two points");
        left = left.roundedToMicrodegrees();
        right = right.roundedToMicrodegrees();
        double width = left.distanceTo(right).meters();
        if (width < MIN_WIDTH_METERS || width > MAX_WIDTH_METERS) {
            throw new IllegalArgumentException(
                "A gate line must be between " + (int) MIN_WIDTH_METERS + " and " + (int) MAX_WIDTH_METERS + " meters long");
        }
    }

    public static GateLine of(GeoPoint left, GeoPoint right) {
        return new GateLine(left, right);
    }

    /** La mateixa línia amb el sentit contrari. */
    public GateLine flipped() {
        return new GateLine(right, left);
    }

    public boolean isInside(GeoPolygon perimeter) {
        return perimeter.containsSegment(left, right);
    }
}
