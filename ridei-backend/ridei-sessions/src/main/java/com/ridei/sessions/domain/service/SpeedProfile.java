package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Velocidad de cada muestra de una grabación, con sus picos (R3) y sus paradas (R24).
 *
 * <ul>
 *   <li>La velocidad bruta es la Doppler × 3,6 si la hay; si no, la R3 con el camino recorrido
 *       {@code i-1 → i → i+1}.</li>
 *   <li>Solo una muestra sin Doppler puede ser pico. Es <b>pico alto</b> si su ventana toca un
 *       salto de ida y vuelta (desviación ≥ {@link #SPIKE_DETOUR_MIN_METERS} y ≥
 *       {@link #SPIKE_DETOUR_RATE_MPS} por segundo) o un tramo de más de
 *       {@link TelemetrySample#MAX_SPEED_MPS}.</li>
 *   <li>Las <b>tiradas lentas</b> son muestras consecutivas por debajo de {@link #SLOW_KMH}
 *       (con tolerancia {@link #SLOW_TOLERANCE_KMH}), saltándose los picos altos. Una tirada de
 *       menos de {@link #STOP_MIN_MILLIS} hace <b>pico bajo</b> a sus muestras sin Doppler; una
 *       de esa duración o más es una <b>parada</b>.</li>
 * </ul>
 *
 * No modifica ni las muestras ni la distancia recorrida: el cronometraje no cambia.
 */
public final class SpeedProfile {

    /** Desviación mínima de un salto de ida y vuelta, para que el ruido de posición no cuente. */
    public static final double SPIKE_DETOUR_MIN_METERS = 5;
    /** Desviación por segundo a partir de la que el salto infla la R3 (15 m/s = 54 km/h). */
    public static final double SPIKE_DETOUR_RATE_MPS = 15;
    /** Velocidad por debajo de la que una muestra es lenta. */
    public static final double SLOW_KMH = 10;
    /** Tolerancia del umbral lento, por la precisión {@code float} de las muestras guardadas. */
    public static final double SLOW_TOLERANCE_KMH = 0.001;
    /** Duración mínima de una tirada lenta para ser parada. */
    public static final long STOP_MIN_MILLIS = 5000;

    /** Una parada: de la primera a la última muestra de la tirada lenta. */
    public record Stop(long fromMillis, long toMillis) {}

    private final List<TelemetrySample> samples;
    private final double[] raw;
    private final boolean[] spike;
    private final List<Stop> stops = new ArrayList<>();

    SpeedProfile(List<TelemetrySample> samples, Vector[] plane, double[] traveled) {
        this.samples = samples;
        int n = samples.size();
        this.raw = new double[n];
        this.spike = new boolean[n];
        for (int i = 0; i < n; i++) {
            Double reported = samples.get(i).speedMps();
            if (reported != null) {
                raw[i] = reported * LapTimer.MPS_TO_KMH;
                continue;
            }
            int a = Math.max(0, i - 1);
            int b = Math.min(n - 1, i + 1);
            long dt = samples.get(b).timeMillis() - samples.get(a).timeMillis();
            raw[i] = dt <= 0 ? 0 : (traveled[b] - traveled[a]) / (dt / 1000.0) * LapTimer.MPS_TO_KMH;
        }
        boolean[] high = markHighSpikes(plane);
        markSlowRuns(high);
    }

    private boolean[] markHighSpikes(Vector[] plane) {
        int n = samples.size();
        boolean[] high = new boolean[n];
        for (int j = 1; j + 1 < n; j++) {
            double detour = distance(plane, j - 1, j) + distance(plane, j, j + 1) - distance(plane, j - 1, j + 1);
            double seconds = seconds(j - 1, j + 1);
            if (detour >= SPIKE_DETOUR_MIN_METERS && seconds > 0 && detour / seconds >= SPIKE_DETOUR_RATE_MPS) {
                markWithoutDoppler(high, j - 1, j + 1);
            }
        }
        for (int k = 0; k + 1 < n; k++) {
            double seconds = seconds(k, k + 1);
            if (seconds > 0 && distance(plane, k, k + 1) / seconds > TelemetrySample.MAX_SPEED_MPS) {
                markWithoutDoppler(high, k, k + 1);
            }
        }
        System.arraycopy(high, 0, spike, 0, n);
        return high;
    }

    private void markSlowRuns(boolean[] high) {
        List<Integer> run = new ArrayList<>();
        for (int i = 0; i < samples.size(); i++) {
            if (high[i]) continue;
            if (raw[i] < SLOW_KMH - SLOW_TOLERANCE_KMH) {
                run.add(i);
            } else {
                closeRun(run);
            }
        }
        closeRun(run);
    }

    private void closeRun(List<Integer> run) {
        if (run.isEmpty()) return;
        long from = samples.get(run.get(0)).timeMillis();
        long to = samples.get(run.get(run.size() - 1)).timeMillis();
        if (to - from >= STOP_MIN_MILLIS) {
            stops.add(new Stop(from, to));
        } else {
            run.stream().filter(i -> samples.get(i).speedMps() == null).forEach(i -> spike[i] = true);
        }
        run.clear();
    }

    private void markWithoutDoppler(boolean[] marks, int from, int to) {
        for (int i = from; i <= to; i++) {
            if (samples.get(i).speedMps() == null) marks[i] = true;
        }
    }

    private static double distance(Vector[] plane, int a, int b) {
        return plane[b].minus(plane[a]).length();
    }

    private double seconds(int a, int b) {
        return (samples.get(b).timeMillis() - samples.get(a).timeMillis()) / 1000.0;
    }

    /** Velocidad bruta de la muestra, en km/h. */
    public double rawKmh(int i) {
        return raw[i];
    }

    /** Si la muestra es un pico, alto o bajo. */
    public boolean isSpike(int i) {
        return spike[i];
    }

    /** Velocidad bruta si la muestra no es pico; vacía si lo es. */
    public OptionalDouble plausibleKmh(int i) {
        return spike[i] ? OptionalDouble.empty() : OptionalDouble.of(raw[i]);
    }

    /**
     * Velocidad en una fracción {@code f} del paso {@code s → s+1}: interpolada si ninguna de las dos
     * es pico, la de la otra si una lo es y vacía si lo son las dos.
     */
    public OptionalDouble plausibleKmhBetween(int s, double f) {
        if (s + 1 >= samples.size()) return plausibleKmh(s);
        boolean a = spike[s];
        boolean b = spike[s + 1];
        if (a && b) return OptionalDouble.empty();
        if (a) return OptionalDouble.of(raw[s + 1]);
        if (b) return OptionalDouble.of(raw[s]);
        return OptionalDouble.of(raw[s] + f * (raw[s + 1] - raw[s]));
    }

    /** Como {@link #plausibleKmhBetween}, situando el instante por tiempo (limitado a la grabación). */
    public OptionalDouble plausibleKmhAt(double timeMillis) {
        int n = samples.size();
        if (n == 0) return OptionalDouble.empty();
        if (n == 1 || timeMillis <= samples.get(0).timeMillis()) return plausibleKmh(0);
        if (timeMillis >= samples.get(n - 1).timeMillis()) return plausibleKmh(n - 1);
        int lo = 0;
        int hi = n - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (samples.get(mid).timeMillis() <= timeMillis) lo = mid; else hi = mid;
        }
        long t0 = samples.get(lo).timeMillis();
        long t1 = samples.get(hi).timeMillis();
        double f = t1 == t0 ? 0 : (timeMillis - t0) / (t1 - t0);
        return plausibleKmhBetween(lo, f);
    }

    /** Si alguna parada se cruza con el intervalo cerrado {@code [fromMillis, toMillis]}. */
    public boolean hasStop(double fromMillis, double toMillis) {
        return stops.stream().anyMatch(s -> s.fromMillis() <= toMillis && s.toMillis() >= fromMillis);
    }

    public List<Stop> stops() {
        return List.copyOf(stops);
    }

    int size() {
        return samples.size();
    }
}
