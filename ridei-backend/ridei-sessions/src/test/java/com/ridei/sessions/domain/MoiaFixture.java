package com.ridei.sessions.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Cas de Moià (funcional §7.1, pla D7): una sessió sintètica i reproduïble d'una xarxa de corriols.
 *
 * <p>Coordenades locals en metres, amb l'origen a la porta P, x cap a l'est i y cap al nord. A la
 * porta el corriol és recte de sud a nord (x = 0): T5 hi arriba des del sud i T1 en surt cap al
 * nord. La resta de la xarxa queda a l'oest, lluny del paddock (x ∈ [7, 80], y ∈ [−25, 25]).
 *
 * <pre>
 *   A (0, 2600) ── T2 (3,1 km) / T3 (4,0 km) ── B (−1200, 0) ── T4 (2,4 km) ── C (0, −1900)
 *   T1: P → A, recte cap al nord (2,6 km, +180 m) · T5: C → P, recte cap al nord (1,9 km, −180 m)
 * </pre>
 *
 * <p>Cronologia (10:00 = {@link #START}): sortida del paddock 2 min · volta 1 26:00 · volta 2
 * 31:00 · a la furgoneta 1 min · parada 8:00 · sortida 1 min · volta 3 25:00 · refredament 6 min.
 * Durada 1:40:00, 5 creuaments de la porta, tots de sud a nord.
 *
 * <p>Generació: 1 Hz; soroll de posició uniforme dins d'un cercle de 5 m, independent a cada
 * mostra; precisió de 6–12 m amb un 2 % a 25–30 m; velocitat Doppler (zero a la parada); altitud
 * GPS amb soroll uniforme de ±8 m i baròmetre relatiu amb ±0,5 m.
 */
public final class MoiaFixture {

    /** 10:00 CEST del 14 de juny de 2026. */
    public static final Instant START = Instant.parse("2026-06-14T08:00:00Z");
    public static final long SEED = 20261221L;

    public static final GeoPoint ORIGIN = GeoPoint.of(41.8100, 2.1000);
    public static final PlanarProjection PLANE = PlanarProjection.around(ORIGIN);

    /** Porta de (−6, 0) a (+6, 0): esquerra i dreta mirant cap al nord (sentit S→N). */
    public static final GeoPoint GATE_LEFT = at(-6, 0);
    public static final GeoPoint GATE_RIGHT = at(6, 0);
    /** Paddock: rectangle x ∈ [7, 80], y ∈ [−25, 25]. */
    public static final List<GeoPoint> PADDOCK = List.of(at(7, -25), at(80, -25), at(80, 25), at(7, 25));
    /** Perímetre del recinte: tota la xarxa a dins. */
    public static final List<GeoPoint> PERIMETER = List.of(at(-2500, -2300), at(300, -2300), at(300, 3000), at(-2500, 3000));
    public static final GeoPoint VAN = at(45, 0);

    public static final double BASE_ALTITUDE = 500;
    public static final double CLIMB = 180;

    // Nodes
    private static final Vector P = new Vector(0, 0);
    private static final Vector A = new Vector(0, 2600);
    private static final Vector B = new Vector(-1200, 0);
    private static final Vector C = new Vector(0, -1900);

    static final List<Vector> T1 = List.of(P, A);
    static final List<Vector> T2 = withLength(A, B, 3100, -1);
    static final List<Vector> T3 = withLength(A, B, 4000, -1);
    static final List<Vector> T4 = withLength(B, C, 2400, -1);
    static final List<Vector> T5 = List.of(C, P);

    private static final Vector VAN_XY = new Vector(45, 0);
    private static final List<Vector> LEAVE_PADDOCK = List.of(VAN_XY, new Vector(75, 0), new Vector(75, 20), new Vector(15, 20),
        new Vector(15, -20), new Vector(75, -20), new Vector(75, -15), new Vector(0, -15), P);
    private static final List<Vector> TO_VAN = List.of(P, new Vector(0, 15), new Vector(75, 15), new Vector(75, 0), VAN_XY);
    private static final List<Vector> BACK_OUT = List.of(VAN_XY, new Vector(75, 0), new Vector(75, -15), new Vector(0, -15), P);
    private static final List<Vector> COOL_DOWN = coolDown();

    private MoiaFixture() {}

    public enum Altitude { BAROMETER_AND_GPS, GPS_ONLY, NONE }

    /** La sessió de Moià, amb baròmetre i altitud GPS. */
    public static List<TelemetrySample> session() {
        return session(Altitude.BAROMETER_AND_GPS);
    }

    public static List<TelemetrySample> session(Altitude altitude) {
        List<Leg> legs = new ArrayList<>();
        legs.add(Leg.moving(LEAVE_PADDOCK, 120, 0));
        legs.addAll(lap(List.of(T1, T2, T4, T5), 420, 480, 360, 300));
        legs.addAll(lap(List.of(T1, T3, T4, T5), 450, 720, 390, 300));
        legs.add(Leg.moving(TO_VAN, 60, 0));
        legs.add(Leg.still(VAN_XY, 480));
        legs.add(Leg.moving(BACK_OUT, 60, 0));
        legs.addAll(lap(List.of(T1, T2, T4, T5), 400, 460, 350, 290));
        legs.add(Leg.moving(COOL_DOWN, 360, 0));
        return generate(legs, altitude, SEED);
    }

    /**
     * Un traçat de circuit tancat cronometrable sobre la mateixa xarxa: la meta és la porta (S→N) i
     * el dibuix és el bucle T1-T2-T4-T5 (≈ 10 km). Per als tests de traçats i perímetres.
     */
    public static com.ridei.sessions.domain.model.TrackGeometry loopGeometry() {
        List<GeoPoint> path = new ArrayList<>();
        for (List<Vector> tram : List.of(T1, T2, T4, T5)) {
            for (int i = 0; i < tram.size() - 1; i++) path.add(PLANE.toGeo(tram.get(i)));
        }
        return com.ridei.sessions.domain.model.TrackGeometry.of(com.ridei.sessions.domain.model.Gate.of(GATE_LEFT, GATE_RIGHT), path);
    }

    /** Instant de la sessió a {@code hh:mm:ss} (10:00:00 és l'inici). */
    public static Instant at(String clock) {
        String[] p = clock.split(":");
        int seconds = (Integer.parseInt(p[0]) - 10) * 3600 + Integer.parseInt(p[1]) * 60 + (p.length > 2 ? Integer.parseInt(p[2]) : 0);
        return START.plusSeconds(seconds);
    }

    public static GeoPoint at(double x, double y) {
        return PLANE.toGeo(new Vector(x, y));
    }

    // ── Generador ───────────────────────────────────────────────────────────────────────────

    /**
     * Un tros de la sessió: un recorregut a velocitat constant, o una parada. Un tros
     * {@code silent} és un forat del GPS: el temps passa i el pilot avança, però no hi ha mostres.
     */
    public record Leg(List<Vector> path, long seconds, double climbMeters, boolean silent) {
        public Leg(List<Vector> path, long seconds, double climbMeters) {
            this(path, seconds, climbMeters, false);
        }

        public static Leg moving(List<Vector> path, long seconds, double climbMeters) {
            return new Leg(path, seconds, climbMeters);
        }

        public static Leg moving(List<Vector> path, long seconds) {
            return new Leg(path, seconds, 0);
        }

        public static Leg still(Vector at, long seconds) {
            return new Leg(List.of(at), seconds, 0);
        }

        /** Forat del GPS de {@code seconds} mentre el pilot recorre {@code path}. */
        public static Leg gap(List<Vector> path, long seconds) {
            return new Leg(path, seconds, 0, true);
        }

        double length() {
            return pathLength(path);
        }
    }

    private static List<Leg> lap(List<List<Vector>> trams, long... seconds) {
        List<Leg> legs = new ArrayList<>();
        for (int i = 0; i < trams.size(); i++) {
            List<Vector> tram = trams.get(i);
            double climb = tram == T1 ? CLIMB : tram == T5 ? -CLIMB : 0;
            legs.add(Leg.moving(tram, seconds[i], climb));
        }
        return legs;
    }

    /**
     * Genera les mostres a 1 Hz dels trossos donats, l'un darrere l'altre des de {@link #START}.
     * L'altitud real comença a {@link #BASE_ALTITUDE} i varia linealment dins de cada tros.
     */
    public static List<TelemetrySample> generate(List<Leg> legs, Altitude altitude, long seed) {
        Random random = new Random(seed);
        List<TelemetrySample> samples = new ArrayList<>();
        long legStart = 0;
        double legAltitude = BASE_ALTITUDE;
        for (int l = 0; l < legs.size(); l++) {
            Leg leg = legs.get(l);
            double length = leg.length();
            double speed = leg.path().size() < 2 ? 0 : length / leg.seconds();
            boolean last = l == legs.size() - 1;
            for (long s = 0; s < leg.seconds() + (last ? 1 : 0) && !leg.silent(); s++) {
                double fraction = (double) s / leg.seconds();
                Vector truth = pointAt(leg.path(), fraction * length);
                double trueAltitude = legAltitude + leg.climbMeters() * fraction;
                samples.add(sample(random, legStart + s, truth, speed, trueAltitude, altitude));
            }
            legStart += leg.seconds();
            legAltitude += leg.climbMeters();
        }
        return samples;
    }

    private static TelemetrySample sample(Random random, long second, Vector truth, double speed, double trueAltitude, Altitude altitude) {
        double r = 5 * Math.sqrt(random.nextDouble());
        double theta = 2 * Math.PI * random.nextDouble();
        Vector noisy = truth.plus(new Vector(r * Math.cos(theta), r * Math.sin(theta)));
        double accuracy = random.nextDouble() < 0.02 ? 25 + 5 * random.nextDouble() : 6 + 6 * random.nextDouble();
        double gpsNoise = -8 + 16 * random.nextDouble();
        double baroNoise = -0.5 + random.nextDouble();
        Double gps = altitude == Altitude.NONE ? null : trueAltitude + gpsNoise;
        Double baro = altitude == Altitude.BAROMETER_AND_GPS ? trueAltitude - BASE_ALTITUDE + baroNoise : null;
        return new TelemetrySample(START.toEpochMilli() + second * 1000, PLANE.toGeo(noisy), speed, accuracy, null,
            gps, gps != null ? 10.0 : null, baro);
    }

    // ── Geometria ───────────────────────────────────────────────────────────────────────────

    /** Recorregut de {@code from} a {@code to} de llargada {@code length}, amb un sol vèrtex desplaçat cap a un costat. */
    private static List<Vector> withLength(Vector from, Vector to, double length, int side) {
        Vector d = to.minus(from);
        double half = d.length() / 2;
        double h = Math.sqrt((length / 2) * (length / 2) - half * half);
        Vector normal = new Vector(-d.y(), d.x()).unit().times(side);
        Vector apex = from.plus(d.times(0.5)).plus(normal.times(h));
        return List.of(from, apex, to);
    }

    private static List<Vector> coolDown() {
        List<Vector> path = new ArrayList<>(List.of(P, new Vector(0, 15), new Vector(15, 15)));
        for (int i = 0; i < 4; i++) {
            path.addAll(List.of(new Vector(15, 20), new Vector(75, 20), new Vector(75, -20), new Vector(15, -20), new Vector(15, 15)));
        }
        path.addAll(List.of(new Vector(45, 15), VAN_XY));
        return List.copyOf(path);
    }

    public static double pathLength(List<Vector> path) {
        double total = 0;
        for (int i = 1; i < path.size(); i++) total += path.get(i).minus(path.get(i - 1)).length();
        return total;
    }

    public static Vector pointAt(List<Vector> path, double distance) {
        if (path.size() == 1) return path.get(0);
        double remaining = distance;
        for (int i = 1; i < path.size(); i++) {
            Vector segment = path.get(i).minus(path.get(i - 1));
            double len = segment.length();
            if (remaining <= len) return path.get(i - 1).plus(segment.times(len == 0 ? 0 : remaining / len));
            remaining -= len;
        }
        return path.get(path.size() - 1);
    }

    /** Distància real recorreguda de la sessió de Moià (≈ 32,5 km). */
    public static double trueDistanceMeters() {
        double laps = 3 * pathLength(T1) + 2 * pathLength(T2) + pathLength(T3) + 3 * pathLength(T4) + 3 * pathLength(T5);
        return laps + pathLength(LEAVE_PADDOCK) + pathLength(TO_VAN) + pathLength(BACK_OUT) + pathLength(COOL_DOWN);
    }
}
