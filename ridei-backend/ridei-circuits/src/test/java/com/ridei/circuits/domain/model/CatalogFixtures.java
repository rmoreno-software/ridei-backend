package com.ridei.circuits.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Datos de prueba compartidos por los tests de dominio y de aplicación. */
public final class CatalogFixtures {

    public static final Instant NOW = Instant.parse("2026-11-04T10:00:00Z");
    public static final UserId PROPOSER = new UserId(UUID.fromString("00000000-0000-4000-8000-000000000001"));
    public static final GeoPoint MONTMELO = GeoPoint.of(41.5700, 2.2611);
    public static final GeoPoint ALCARRAS = GeoPoint.of(41.5530, 0.5170);

    private CatalogFixtures() {
    }

    public static TrackSpec track(Discipline discipline, String name) {
        return new TrackSpec(discipline, TrackName.of(name));
    }

    public static LayoutSpec layout(String name, int meters, Integer turns, Direction direction) {
        return new LayoutSpec(LayoutName.of(name), Length.ofMeters(meters), Turns.ofNullable(turns), direction);
    }

    /** Layout pendiente: solo nombre, sin la geometría que calcula la primera sesión. */
    public static LayoutSpec pendingLayout(String name) {
        return new LayoutSpec(LayoutName.of(name), null, null, null);
    }

    public static Venue venue(String name, GeoPoint location, TrackSpec firstTrack, LayoutSpec firstLayout) {
        return Venue.propose(VenueName.of(name), CountryCode.of("ES"), location, null, PROPOSER, firstTrack, firstLayout, NOW);
    }

    public static Venue venue(String name, GeoPoint location, TrackSpec firstTrack) {
        return venue(name, location, firstTrack, null);
    }

    /** Montmeló con su track de velocidad y el trazado GP (datos ficticios para tests). */
    public static Venue montmelo() {
        return venue("Circuit de Barcelona-Catalunya", MONTMELO,
            track(Discipline.ROAD_RACING, "Velocidad"),
            layout("GP", 4657, 14, Direction.CLOCKWISE));
    }

    public static Venue alcarras() {
        return venue("Circuit d'Alcarràs", ALCARRAS, track(Discipline.ROAD_RACING, "Velocidad"));
    }

    /** Origen del cas de Moià (funcional §7.1): x a l'est i y al nord, en metres. */
    public static final GeoPoint MOIA = GeoPoint.of(41.81, 2.10);

    /** Punt a (x, y) metres de {@link #MOIA}. */
    public static GeoPoint moia(double x, double y) {
        return GeoPoint.of(MOIA.latitude() + y / 111_195.0,
            MOIA.longitude() + x / (111_195.0 * Math.cos(Math.toRadians(MOIA.latitude()))));
    }

    /** Rectangle de Moià entre (x1, y1) i (x2, y2) metres. */
    public static GeoPolygon rect(double x1, double y1, double x2, double y2) {
        return GeoPolygon.of(java.util.List.of(moia(x1, y1), moia(x2, y1), moia(x2, y2), moia(x1, y2)));
    }

    /** Línia de porta horitzontal de Moià a l'alçada y, de x1 (esquerra) a x2 (dreta). */
    public static GateLine gate(double x1, double x2, double y) {
        return GateLine.of(moia(x1, y), moia(x2, y));
    }

    /** Recinte de Moià amb una pista ENDURO (TRAIL_NETWORK) sense perímetre. */
    public static Venue moiaVenue() {
        return venue("Enduro Moià", MOIA, track(Discipline.ENDURO, "Corriols"));
    }

    public static Track onlyTrack(Venue venue) {
        return venue.activeTracks().get(0);
    }
}
