package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.List;

import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.Stop;
import com.ridei.sessions.domain.model.StopKind;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Mètriques de sessió (R18–R25, R64, R66; pla §0.3 i §0.4): durada, parades segons el perfil,
 * temps en moviment, distància i desnivell.
 *
 * <ul>
 *   <li>Les mostres que fa servir el perfil són les que accepta la seva precisió (R19); la
 *       durada va de la primera a l'última mostra de la telemetria (R20).</li>
 *   <li>Parades: off-road amb {@link OffRoadStopDetector}; circuit, les de boxes de
 *       {@link SpeedProfile} (sense canvis). Les pauses són parades senceres en tots dos.</li>
 *   <li>Distància, fora de les parades: amb Doppler (≥ 90 % de les mostres) s'integra la
 *       velocitat; sense, es sumen les distàncies entre posicions mitjanes de 5 s remostrejades
 *       cada 5 s. Un forat que compta com a moviment suma la línia recta.</li>
 * </ul>
 */
public final class SessionMetricsCalculator {

    private static final double DOPPLER_SHARE = 0.9;
    private static final long BUCKET_MILLIS = 5_000;

    private SessionMetricsCalculator() {}

    /**
     * @param metrics       mètriques de la sessió
     * @param stops         parades segons el perfil, en ordre ({@code inPaddock} nul: el decideix el processament)
     * @param stopIntervals les mateixes parades, amb el centroide
     * @param usableSamples mostres que el perfil accepta (R19)
     */
    public record Result(SessionMetrics metrics, List<Stop> stops, List<StopInterval> stopIntervals, List<TelemetrySample> usableSamples) {}

    public static Result calculate(Telemetry telemetry, ProcessingProfile profile, List<Pause> pauses, ProcessingSettings settings) {
        return calculate(telemetry, profile, pauses, telemetry.detectedAltitudeSource(), settings);
    }

    public static Result calculate(
        Telemetry telemetry, ProcessingProfile profile, List<Pause> pauses, AltitudeSource altitudeSource, ProcessingSettings settings
    ) {
        List<TelemetrySample> all = telemetry.samples();
        List<TelemetrySample> usable = all.stream().filter(profile::accepts).toList();
        long first = all.get(0).timeMillis();
        long last = all.get(all.size() - 1).timeMillis();
        long duration = last - first;
        AltitudeSource requested = altitudeSource != null ? altitudeSource : AltitudeSource.NONE;
        if (usable.size() < 2) {
            // El perfil no deixa prou mostres (pla §0.10): sense moviment, parades ni distància.
            Long gain = ElevationGainFilter.gain(all, requested, settings);
            AltitudeSource used = gain == null ? AltitudeSource.NONE : requested;
            return new Result(new SessionMetrics(duration, 0, 0, gain, used, 0), List.of(), List.of(), usable);
        }

        List<StopInterval> intervals = profile == ProcessingProfile.OFF_ROAD
            ? OffRoadStopDetector.detect(usable, pauses, profile, settings)
            : pitStops(usable, pauses);
        StopKind kind = profile == ProcessingProfile.OFF_ROAD ? StopKind.OFF_ROAD : StopKind.PIT;
        List<Stop> stops = intervals.stream()
            .filter(i -> i.durationMillis() > 0)
            .map(i -> new Stop(java.time.Instant.ofEpochMilli(i.fromMillis()), i.durationMillis(), kind, null))
            .toList();
        long stopped = intervals.stream().mapToLong(i -> i.overlapMillis(first, last)).sum();
        long moving = Math.max(0, duration - stopped);

        long distance = Math.round(distanceMeters(usable, intervals, pauses, profile));
        AltitudeSource source = altitudeSource != null ? altitudeSource : AltitudeSource.NONE;
        Long gain = ElevationGainFilter.gain(all, source, settings);
        if (gain == null) source = AltitudeSource.NONE;

        SessionMetrics metrics = new SessionMetrics(duration, moving, distance, gain, source, stops.size());
        return new Result(metrics, stops, intervals.stream().filter(i -> i.durationMillis() > 0).toList(), usable);
    }

    private static List<StopInterval> pitStops(List<TelemetrySample> samples, List<Pause> pauses) {
        if (samples.size() < 2) return OffRoadStopDetector.mergeWithPauses(List.of(), pauses, new long[0]);
        PlanarProjection projection = PlanarProjection.around(samples.get(0).position());
        Vector[] plane = new Vector[samples.size()];
        double[] traveled = new double[samples.size()];
        for (int i = 0; i < samples.size(); i++) {
            plane[i] = projection.toPlane(samples.get(i).position());
            traveled[i] = i == 0 ? 0 : traveled[i - 1] + step(samples, plane, i);
        }
        long[] time = samples.stream().mapToLong(TelemetrySample::timeMillis).toArray();
        List<StopInterval> stops = new ArrayList<>();
        for (SpeedProfile.Stop stop : new SpeedProfile(samples, plane, traveled).stops()) {
            int from = OffRoadStopDetector.lowerBound(time, stop.fromMillis());
            int to = OffRoadStopDetector.lowerBound(time, stop.toMillis());
            stops.add(new StopInterval(stop.fromMillis(), stop.toMillis(),
                OffRoadStopDetector.centroidOf(samples.subList(from, Math.min(samples.size(), to + 1)))));
        }
        return OffRoadStopDetector.mergeWithPauses(stops, pauses, time);
    }

    /** Com {@code LapTimer}: Doppler integrada si totes dues mostres en tenen; si no, la recta. */
    private static double step(List<TelemetrySample> samples, Vector[] plane, int i) {
        TelemetrySample previous = samples.get(i - 1);
        TelemetrySample current = samples.get(i);
        if (previous.speedMps() != null && current.speedMps() != null) {
            double seconds = (current.timeMillis() - previous.timeMillis()) / 1000.0;
            return (previous.speedMps() + current.speedMps()) / 2 * seconds;
        }
        return plane[i].minus(plane[i - 1]).length();
    }

    static double distanceMeters(List<TelemetrySample> samples, List<StopInterval> stops, List<Pause> pauses, ProcessingProfile profile) {
        if (samples.size() < 2) return 0;
        PlanarProjection projection = PlanarProjection.around(samples.get(0).position());
        Vector[] plane = samples.stream().map(s -> projection.toPlane(s.position())).toArray(Vector[]::new);
        long withDoppler = samples.stream().filter(s -> s.speedMps() != null).count();
        if (withDoppler >= DOPPLER_SHARE * samples.size()) {
            double total = 0;
            for (int i = 1; i < samples.size(); i++) {
                long from = samples.get(i - 1).timeMillis();
                long to = samples.get(i).timeMillis();
                if (inStop(stops, from, to)) continue;
                if (to - from >= profile.lapGapMillis()) {
                    if (OffRoadStopDetector.isGap(from, to, pauses, profile)) total += plane[i].minus(plane[i - 1]).length();
                    continue;
                }
                total += step(samples, plane, i);
            }
            return total;
        }
        return bucketDistance(samples, plane, stops);
    }

    /** Sense Doppler: posicions mitjanes de 5 s, cada 5 s; no suma entre cubetes que cauen en una parada. */
    private static double bucketDistance(List<TelemetrySample> samples, Vector[] plane, List<StopInterval> stops) {
        long origin = samples.get(0).timeMillis();
        List<double[]> buckets = new ArrayList<>(); // {x, y, t}
        long currentBucket = -1;
        double sx = 0, sy = 0, st = 0;
        int count = 0;
        for (int i = 0; i < samples.size(); i++) {
            long bucket = (samples.get(i).timeMillis() - origin) / BUCKET_MILLIS;
            if (bucket != currentBucket && count > 0) {
                buckets.add(new double[] {sx / count, sy / count, st / count});
                sx = sy = st = 0;
                count = 0;
            }
            currentBucket = bucket;
            sx += plane[i].x();
            sy += plane[i].y();
            st += samples.get(i).timeMillis();
            count++;
        }
        if (count > 0) buckets.add(new double[] {sx / count, sy / count, st / count});
        double total = 0;
        for (int k = 1; k < buckets.size(); k++) {
            double[] a = buckets.get(k - 1);
            double[] b = buckets.get(k);
            if (inStop(stops, (long) a[2], (long) b[2])) continue;
            total += Math.hypot(b[0] - a[0], b[1] - a[1]);
        }
        return total;
    }

    /** El tram {@code [from, to]} cau sencer dins d'una parada (pel seu punt mig). */
    private static boolean inStop(List<StopInterval> stops, long from, long to) {
        long middle = from + (to - from) / 2;
        return stops.stream().anyMatch(s -> s.contains(middle));
    }
}
