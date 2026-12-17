package com.ridei.sessions.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TrackGeometry;
import com.ridei.sessions.domain.model.VenueId;

/**
 * Óvalo sintético para las pruebas de velocidad: dos rectas de 700 m y dos curvas de 150 m de
 * radio, en sentido antihorario, con la meta en mitad de la recta de abajo (y = 0, hacia +x).
 *
 * <p>Las muestras se generan en el tiempo (no en la distancia, así una parada no se queda en un
 * bucle) y la posición avanza con la regla del trapecio, igual que {@code traveled[]} integra la
 * velocidad Doppler: la distancia recorrida y la posición coinciden. Después se puede quitar el
 * Doppler, mover o desplazar una muestra (salto de GPS) o congelarla.
 */
public final class SpeedFixture {

    public static final GeoPoint ORIGIN = GeoPoint.of(41.0, 2.0);
    public static final PlanarProjection PLANE = PlanarProjection.around(ORIGIN);
    private static final double HALF_STRAIGHT = 350;
    private static final double RADIUS = 150;
    private static final List<Vector> RING = stadium(1.0);
    private static final double ARC = arcLength(RING);
    public static final double RING_METERS = perimeter(RING);
    /** Curva de la derecha, recta de enfrente y curva de la izquierda (distancia desde la meta). */
    public static final double RIGHT_TURN = HALF_STRAIGHT + ARC / 2;
    public static final double BACK_STRAIGHT = HALF_STRAIGHT + ARC + HALF_STRAIGHT;
    public static final double LEFT_TURN = BACK_STRAIGHT + HALF_STRAIGHT + ARC / 2;

    /** Meta de 30 m (izquierda = interior del óvalo). */
    public static final Gate FINISH_LINE = Gate.of(PLANE.toGeo(new Vector(0, 15)), PLANE.toGeo(new Vector(0, -15)));
    public static final TrackGeometry GEOMETRY = TrackGeometry.of(FINISH_LINE, toGeo(RING));
    /** El mismo óvalo un 10 % más grande, con la misma meta: el catálogo cambió el dibujo (VEL-27). */
    public static final TrackGeometry LONGER_GEOMETRY = TrackGeometry.of(FINISH_LINE, toGeo(stadium(1.1)));

    public static final VenueId VENUE_ID = VenueId.of("10000000-0000-4000-8000-0000000000aa");
    public static final LayoutId LAYOUT_ID = LayoutId.of("30000000-0000-4000-8000-0000000000aa");
    public static final LayoutSnapshot LAYOUT = layout(GEOMETRY);

    /** Velocidad al pasar por meta en todas las vueltas: dentro de cualquier rango de prueba. */
    public static final double FINISH_KMH = 180;
    public static final long START_MILLIS = 1_795_000_000_000L;

    private SpeedFixture() {}

    public static LayoutSnapshot layout(TrackGeometry geometry) {
        return new LayoutSnapshot(VENUE_ID, "Circuit de l'Oval", "Velocitat", LAYOUT_ID, "Oval", geometry);
    }

    public static Ride ride(double hz) {
        return new Ride(hz);
    }

    /** Muestra en un punto del plano (m), {@code kmh} = Doppler en km/h o {@code null}. */
    public static TelemetrySample sample(long offsetMillis, double x, double y, Double kmh) {
        return new TelemetrySample(START_MILLIS + offsetMillis, PLANE.toGeo(new Vector(x, y)), kmh == null ? null : kmh / 3.6, 5.0, null);
    }

    /** Como las guarda {@code TelemetryCodec}: la velocidad pasa por un {@code float}. */
    public static List<TelemetrySample> throughFloat(List<TelemetrySample> samples) {
        return samples.stream()
            .map(s -> new TelemetrySample(s.timeMillis(), s.position(),
                s.speedMps() == null ? null : (double) s.speedMps().floatValue(), s.accuracyMeters(), s.leanDegrees()))
            .toList();
    }

    // ── Tanda ───────────────────────────────────────────────────────────────────────────

    /** Una muestra antes de construirla: posición sobre el óvalo, desplazamiento lateral y Doppler. */
    public static final class Spec {
        long timeMillis;
        double distance;
        double lateral;
        Double kmh;
        Vector fixedPlane;

        public long timeMillis() { return START_MILLIS + timeMillis; }
        public double distance() { return distance; }
        public Double kmh() { return kmh; }

        public Spec kmh(Double value) { this.kmh = value; return this; }
        public Spec noDoppler() { return kmh(null); }
        public Spec at(double distance) { this.distance = distance; return this; }
        /** Metros a la izquierda (+) o a la derecha (−) de la pista. */
        public Spec lateral(double meters) { this.lateral = meters; return this; }
        /** El GPS repite la posición de otra muestra. */
        public Spec samePositionAs(Spec other) { this.fixedPlane = other.plane(); return this; }

        public Vector plane() {
            if (fixedPlane != null) return fixedPlane;
            return pointAt(distance).plus(directionAt(distance).leftNormal().times(lateral));
        }

        TelemetrySample sample() {
            return new TelemetrySample(timeMillis(), PLANE.toGeo(plane()), kmh == null ? null : kmh / 3.6, 5.0, null);
        }
    }

    /**
     * Vueltas al óvalo a una frecuencia fija. Cada vuelta pasa por meta a {@link #FINISH_KMH}, baja
     * a su mínima en la curva de la derecha y sube a su máxima en la recta de enfrente (mesetas
     * más largas que la separación entre muestras, así alguna da el valor exacto). La vuelta de
     * salida empieza 300 m antes de la meta y la de entrada acaba 300 m después.
     */
    public static final class Ride {
        private final long stepMillis;
        private int laps = 1;
        private final Map<Integer, double[]> ranges = new HashMap<>();
        private final List<Stop> stops = new ArrayList<>();
        private List<Spec> specs;
        private final List<Integer> stopStarts = new ArrayList<>();

        private record Stop(double at, int samples, double kmh, boolean doppler) {}

        private Ride(double hz) {
            this.stepMillis = Math.round(1000 / hz);
        }

        public Ride laps(int laps) {
            this.laps = laps;
            return this;
        }

        /** Mínima y máxima de la vuelta {@code lap} (1 = primera cronometrada). */
        public Ride lap(int lap, double minKmh, double maxKmh) {
            ranges.put(lap, new double[] {minKmh, maxKmh});
            return this;
        }

        /** La moto llega a {@code distance} de la vuelta {@code lap} y rueda {@code samples} muestras a {@code kmh}. */
        public Ride stop(int lap, double distance, int samples, double kmh) {
            stops.add(new Stop((lap - 1) * RING_METERS + distance, samples, kmh, true));
            return this;
        }

        /** Parada sin Doppler: el GPS repite la posición {@code samples} muestras. */
        public Ride frozenStop(int lap, double distance, int samples) {
            stops.add(new Stop((lap - 1) * RING_METERS + distance, samples, 0, false));
            return this;
        }

        public List<Spec> specs() {
            if (specs == null) specs = generate();
            return specs;
        }

        public Spec spec(int index) {
            return specs().get(index);
        }

        /** Índice de la primera muestra de la parada {@code k} (en orden de distancia). */
        public int stopStart(int k) {
            specs();
            return stopStarts.get(k);
        }

        /** Índice de la primera muestra en o después de {@code distance} de la vuelta {@code lap}. */
        public int indexAt(int lap, double distance) {
            double target = (lap - 1) * RING_METERS + distance;
            List<Spec> all = specs();
            for (int i = 0; i < all.size(); i++) if (all.get(i).distance >= target) return i;
            throw new IllegalArgumentException("No sample at " + target);
        }

        /**
         * Quita el Doppler de la muestra y la desplaza de lado (salto de GPS) hasta que su
         * velocidad calculada con la posición (R3) sea {@code r3Kmh}.
         */
        public Ride jump(int index, double r3Kmh) {
            Spec spec = spec(index).noDoppler();
            double low = 0;
            double high = 2000;
            for (int k = 0; k < 100; k++) {
                double h = (low + high) / 2;
                spec.lateral(h);
                if (r3Kmh(index) < r3Kmh) low = h;
                else high = h;
            }
            spec.lateral((low + high) / 2);
            return this;
        }

        /** R3 con las posiciones planas (vale si la muestra y sus vecinas no tienen Doppler o son colineales). */
        public double r3Kmh(int index) {
            Vector a = spec(index - 1).plane();
            Vector b = spec(index).plane();
            Vector c = spec(index + 1).plane();
            double seconds = (spec(index + 1).timeMillis - spec(index - 1).timeMillis) / 1000.0;
            return (b.minus(a).length() + c.minus(b).length()) / seconds * 3.6;
        }

        public List<TelemetrySample> samples() {
            return specs().stream().map(Spec::sample).toList();
        }

        private double speedAt(double distance) {
            int lap = (int) Math.floor(distance / RING_METERS) + 1;
            double[] range = ranges.get(lap);
            if (range == null) return FINISH_KMH;
            double d = distance - (lap - 1) * RING_METERS;
            double lo = range[0];
            double hi = range[1];
            double[][] knots = {
                {0, FINISH_KMH}, {150, FINISH_KMH},
                {RIGHT_TURN - 60, lo}, {RIGHT_TURN + 60, lo},
                {BACK_STRAIGHT - 90, hi}, {BACK_STRAIGHT + 90, hi},
                {LEFT_TURN, FINISH_KMH}, {RING_METERS, FINISH_KMH}};
            for (int k = 1; k < knots.length; k++) {
                if (d <= knots[k][0]) {
                    double f = (d - knots[k - 1][0]) / (knots[k][0] - knots[k - 1][0]);
                    return knots[k - 1][1] + f * (knots[k][1] - knots[k - 1][1]);
                }
            }
            return FINISH_KMH;
        }

        private List<Spec> generate() {
            List<Stop> pending = new ArrayList<>(stops);
            pending.sort(Comparator.comparingDouble(Stop::at));
            double dt = stepMillis / 1000.0;
            double end = laps * RING_METERS + 300;
            List<Spec> out = new ArrayList<>();
            double s = -300;
            double v = speedAt(s);
            long t = 0;
            out.add(spec(t, s, v));
            int hold = 0;
            Stop holding = null;
            while (s < end) {
                t += stepMillis;
                if (hold > 0) {
                    s += (v + holding.kmh()) / 2 / 3.6 * dt;
                    v = holding.kmh();
                    hold--;
                    out.add(spec(t, s, holding.doppler() ? v : null));
                    continue;
                }
                double next = speedAt(s + v / 3.6 * dt);
                double candidate = s + (v + next) / 2 / 3.6 * dt;
                if (!pending.isEmpty() && candidate >= pending.get(0).at()) {
                    holding = pending.remove(0);
                    s = holding.at();
                    v = holding.kmh();
                    hold = holding.samples() - 1;
                    stopStarts.add(out.size());
                    out.add(spec(t, s, holding.doppler() ? v : null));
                    continue;
                }
                s = candidate;
                v = next;
                out.add(spec(t, s, v));
            }
            return out;
        }

        private static Spec spec(long t, double distance, Double kmh) {
            Spec spec = new Spec();
            spec.timeMillis = t;
            spec.distance = distance;
            spec.kmh = kmh;
            return spec;
        }
    }

    // ── Geometría ───────────────────────────────────────────────────────────────────────

    public static Vector pointAt(double distance) {
        double d = ((distance % RING_METERS) + RING_METERS) % RING_METERS;
        double walked = 0;
        for (int i = 0; i < RING.size(); i++) {
            Vector a = RING.get(i);
            Vector b = RING.get((i + 1) % RING.size());
            double segment = b.minus(a).length();
            if (walked + segment >= d) return a.plus(b.minus(a).times((d - walked) / segment));
            walked += segment;
        }
        return RING.get(0);
    }

    public static Vector directionAt(double distance) {
        return pointAt(distance + 0.01).minus(pointAt(distance - 0.01)).unit();
    }

    private static List<Vector> stadium(double scale) {
        List<Vector> ring = new ArrayList<>();
        ring.add(new Vector(0, 0));
        ring.add(new Vector(HALF_STRAIGHT, 0));
        for (int a = -80; a <= 90; a += 10) {
            double r = Math.toRadians(a);
            ring.add(new Vector(HALF_STRAIGHT + RADIUS * Math.cos(r), RADIUS + RADIUS * Math.sin(r)));
        }
        ring.add(new Vector(-HALF_STRAIGHT, 2 * RADIUS));
        for (int a = 100; a <= 270; a += 10) {
            double r = Math.toRadians(a);
            ring.add(new Vector(-HALF_STRAIGHT + RADIUS * Math.cos(r), RADIUS + RADIUS * Math.sin(r)));
        }
        return ring.stream().map(p -> p.times(scale)).toList();
    }

    private static double arcLength(List<Vector> ring) {
        double meters = 0;
        // de (350, 0) a (350, 300): índices 1 a 19
        for (int i = 1; i < 19; i++) meters += ring.get(i + 1).minus(ring.get(i)).length();
        return meters;
    }

    private static double perimeter(List<Vector> ring) {
        double meters = 0;
        for (int i = 0; i < ring.size(); i++) meters += ring.get((i + 1) % ring.size()).minus(ring.get(i)).length();
        return meters;
    }

    private static List<GeoPoint> toGeo(List<Vector> ring) {
        return ring.stream().map(PLANE::toGeo).toList();
    }
}
