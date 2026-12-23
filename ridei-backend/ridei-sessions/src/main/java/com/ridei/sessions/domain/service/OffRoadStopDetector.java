package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Parades off-road (R21, R64, R66; pla §0.3).
 *
 * <ol>
 *   <li>Velocitat de cada mostra: la Doppler; sense, el desplaçament entre les posicions mitjanes
 *       de 5 s centrades a {@code t − 5 s} i {@code t + 5 s}.</li>
 *   <li>Mediana mòbil d'aquesta velocitat ({@code medianWindowMillis}, centrada).</li>
 *   <li>Un tram entre dues mostres consecutives és quiet si totes dues tenen la mediana per sota
 *       de {@code stopMedianKmh}; un forat (salt ≥ el forat de volta del perfil, fora d'una pausa)
 *       és quiet si les posicions d'abans i de després són a ≤ {@code gapStillRadiusMeters}, i si
 *       no, moviment.</li>
 *   <li>Una parada és una tirada de trams quiets de ≥ {@code stopMinMillis} amb totes les
 *       mostres a ≤ {@code stopRadiusMeters} del centroide. Si una mostra trenca el radi, la
 *       tirada es talla i en comença una altra.</li>
 *   <li>Cada pausa és una parada sencera i es fusiona amb les parades que la toquen (sense cap
 *       mostra entremig).</li>
 * </ol>
 */
public final class OffRoadStopDetector {

    private static final double MPS_TO_KMH = 3.6;
    private static final long HALF_WINDOW_OFFSET_MILLIS = 5_000;
    private static final long POSITION_WINDOW_MILLIS = 5_000;

    private OffRoadStopDetector() {}

    public static List<StopInterval> detect(
        List<TelemetrySample> samples, List<Pause> pauses, ProcessingProfile profile, ProcessingSettings settings
    ) {
        if (samples.isEmpty()) return pausesOnly(pauses);
        PlanarProjection projection = PlanarProjection.around(samples.get(0).position());
        Vector[] plane = samples.stream().map(s -> projection.toPlane(s.position())).toArray(Vector[]::new);
        long[] time = samples.stream().mapToLong(TelemetrySample::timeMillis).toArray();
        double[] median = medianKmh(samples, plane, time, settings.medianWindowMillis());

        List<StopInterval> stops = new ArrayList<>();
        List<Integer> run = new ArrayList<>();
        for (int i = 1; i < samples.size(); i++) {
            boolean still = isStill(i, plane, time, median, pauses, profile, settings);
            if (!still) {
                close(run, plane, time, projection, settings, stops);
                continue;
            }
            if (run.isEmpty()) run.add(i - 1);
            if (!fitsRadius(run, i, plane, settings.stopRadiusMeters())) {
                close(run, plane, time, projection, settings, stops);
                run.add(i - 1);
                if (!fitsRadius(run, i, plane, settings.stopRadiusMeters())) {
                    run.clear();
                    run.add(i);
                    continue;
                }
            }
            run.add(i);
        }
        close(run, plane, time, projection, settings, stops);
        return mergeWithPauses(stops, pauses, time);
    }

    /** Un forat de la traça: salt de temps ≥ el forat de volta del perfil que no és una pausa. */
    static boolean isGap(long fromMillis, long toMillis, List<Pause> pauses, ProcessingProfile profile) {
        if (toMillis - fromMillis < profile.lapGapMillis()) return false;
        return pauses.stream().noneMatch(p -> p.from().toEpochMilli() <= toMillis && p.to().toEpochMilli() >= fromMillis);
    }

    private static boolean isStill(
        int i, Vector[] plane, long[] time, double[] median, List<Pause> pauses, ProcessingProfile profile, ProcessingSettings settings
    ) {
        long dt = time[i] - time[i - 1];
        if (dt >= profile.lapGapMillis()) {
            if (!isGap(time[i - 1], time[i], pauses, profile)) return false; // a través d'una pausa: el posa la pausa
            return plane[i].minus(plane[i - 1]).length() <= settings.gapStillRadiusMeters();
        }
        return median[i - 1] < settings.stopMedianKmh() && median[i] < settings.stopMedianKmh();
    }

    private static boolean fitsRadius(List<Integer> run, int candidate, Vector[] plane, double radius) {
        double sx = plane[candidate].x(), sy = plane[candidate].y();
        double minX = sx, maxX = sx, minY = sy, maxY = sy;
        for (int k : run) {
            sx += plane[k].x();
            sy += plane[k].y();
            minX = Math.min(minX, plane[k].x());
            maxX = Math.max(maxX, plane[k].x());
            minY = Math.min(minY, plane[k].y());
            maxY = Math.max(maxY, plane[k].y());
        }
        int n = run.size() + 1;
        Vector centroid = new Vector(sx / n, sy / n);
        double bound = Math.max(Math.hypot(Math.max(maxX - centroid.x(), centroid.x() - minX), Math.max(maxY - centroid.y(), centroid.y() - minY)), 0);
        if (bound <= radius) return true;
        if (plane[candidate].minus(centroid).length() > radius) return false;
        for (int k : run) {
            if (plane[k].minus(centroid).length() > radius) return false;
        }
        return true;
    }

    private static void close(
        List<Integer> run, Vector[] plane, long[] time, PlanarProjection projection, ProcessingSettings settings, List<StopInterval> stops
    ) {
        if (run.size() >= 2) {
            long from = time[run.get(0)];
            long to = time[run.get(run.size() - 1)];
            if (to - from >= settings.stopMinMillis()) {
                double sx = 0, sy = 0;
                for (int k : run) {
                    sx += plane[k].x();
                    sy += plane[k].y();
                }
                stops.add(new StopInterval(from, to, projection.toGeo(new Vector(sx / run.size(), sy / run.size()))));
            }
        }
        run.clear();
    }

    static List<StopInterval> mergeWithPauses(List<StopInterval> stops, List<Pause> pauses, long[] time) {
        List<StopInterval> all = new ArrayList<>(stops);
        for (Pause pause : pauses) {
            all.add(new StopInterval(pause.from().toEpochMilli(), pause.to().toEpochMilli(), null));
        }
        all.sort(Comparator.comparingLong(StopInterval::fromMillis));
        List<StopInterval> merged = new ArrayList<>();
        for (StopInterval next : all) {
            if (!merged.isEmpty()) {
                StopInterval last = merged.get(merged.size() - 1);
                if (next.fromMillis() <= last.toMillis() || noSampleBetween(time, last.toMillis(), next.fromMillis())) {
                    merged.set(merged.size() - 1, new StopInterval(last.fromMillis(), Math.max(last.toMillis(), next.toMillis()),
                        last.centroid() != null ? last.centroid() : next.centroid()));
                    continue;
                }
            }
            merged.add(next);
        }
        return List.copyOf(merged);
    }

    private static boolean noSampleBetween(long[] time, long from, long to) {
        int i = Arrays.binarySearch(time, from + 1);
        int idx = i >= 0 ? i : -i - 1;
        return idx >= time.length || time[idx] >= to;
    }

    private static List<StopInterval> pausesOnly(List<Pause> pauses) {
        return mergeWithPauses(List.of(), pauses, new long[0]);
    }

    // ── Velocitat ───────────────────────────────────────────────────────────────────────────

    static double[] speedKmh(List<TelemetrySample> samples, Vector[] plane, long[] time) {
        int n = samples.size();
        double[] speed = new double[n];
        for (int i = 0; i < n; i++) {
            Double doppler = samples.get(i).speedMps();
            if (doppler != null) {
                speed[i] = doppler * MPS_TO_KMH;
                continue;
            }
            Mean before = mean(plane, time, time[i] - HALF_WINDOW_OFFSET_MILLIS, i);
            Mean after = mean(plane, time, time[i] + HALF_WINDOW_OFFSET_MILLIS, i);
            double seconds = (after.time - before.time) / 1000.0;
            speed[i] = seconds <= 0 ? 0 : after.position.minus(before.position).length() / seconds * MPS_TO_KMH;
        }
        return speed;
    }

    private record Mean(Vector position, double time) {}

    /** Posició i instant mitjans de les mostres a ±2,5 s de {@code center}; sense cap, la mostra {@code i}. */
    private static Mean mean(Vector[] plane, long[] time, long center, int i) {
        long from = center - POSITION_WINDOW_MILLIS / 2;
        long to = center + POSITION_WINDOW_MILLIS / 2;
        double sx = 0, sy = 0, st = 0;
        int count = 0;
        int start = lowerBound(time, from);
        for (int k = start; k < time.length && time[k] <= to; k++) {
            sx += plane[k].x();
            sy += plane[k].y();
            st += time[k];
            count++;
        }
        if (count == 0) return new Mean(plane[i], time[i]);
        return new Mean(new Vector(sx / count, sy / count), st / count);
    }

    static double[] medianKmh(List<TelemetrySample> samples, Vector[] plane, long[] time, long windowMillis) {
        double[] speed = speedKmh(samples, plane, time);
        int n = samples.size();
        double[] median = new double[n];
        int lo = 0, hi = 0;
        for (int i = 0; i < n; i++) {
            while (time[lo] < time[i] - windowMillis / 2) lo++;
            while (hi + 1 < n && time[hi + 1] <= time[i] + windowMillis / 2) hi++;
            double[] window = Arrays.copyOfRange(speed, lo, hi + 1);
            Arrays.sort(window);
            int m = window.length;
            median[i] = m % 2 == 1 ? window[m / 2] : (window[m / 2 - 1] + window[m / 2]) / 2;
        }
        return median;
    }

    static int lowerBound(long[] time, long value) {
        int lo = 0, hi = time.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (time[mid] < value) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    static GeoPoint centroidOf(List<TelemetrySample> samples) {
        double lat = 0, lon = 0;
        for (TelemetrySample s : samples) {
            lat += s.position().latitude();
            lon += s.position().longitude();
        }
        return GeoPoint.of(lat / samples.size(), lon / samples.size());
    }
}
