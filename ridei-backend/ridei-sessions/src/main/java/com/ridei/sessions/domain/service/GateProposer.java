package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Proposta automàtica de porta (R7, R57; pla §0.7), només amb el model {@code NETWORK}, sense porta
 * i amb les propostes activades (ho decideix qui la crida).
 *
 * <ol>
 *   <li>La traça es redueix a 1 Hz i se suavitza (mitjana de ±2,5 s). Es reparteix en una graella
 *       de 25 m i només s'avaluen les cel·les per on passen almenys 2 trossos separats per més de
 *       300 m de recorregut.</li>
 *   <li>A cada candidat (cada 5 m de recorregut dins d'aquestes cel·les), una línia de
 *       {@code gateProposalLineMeters} perpendicular al rumb local. Es compten els creuaments de la
 *       sessió (amb {@link GateCrossingDetector}, només als trams de les cel·les veïnes). El sentit
 *       és el majoritari, i cal ≥ 2 creuaments en aquell sentit.</li>
 *   <li>Es descarten els candidats a ≤ {@code gateDiscardRadiusMeters} dels punts exclosos
 *       (descarts) i els que tenen el centre dins del paddock o a menys de 5 m de la seva vora.</li>
 *   <li>Es queden els de més creuaments. Desempat: amb paddock, el més proper a la seva vora; sense,
 *       el de menys suma de distàncies a la primera i a l'última mostra.</li>
 * </ol>
 */
public final class GateProposer {

    private static final double CELL_METERS = 25;
    private static final double CANDIDATE_STEP_METERS = 5;
    private static final double SEPARATION_METERS = 300;
    private static final double HEADING_HALF_SPAN_METERS = 10;
    private static final double PADDOCK_MARGIN_METERS = 5;
    private static final long SMOOTHING_HALF_WINDOW_MILLIS = 2_500;
    private static final int MIN_CROSSINGS = 2;

    private GateProposer() {}

    /**
     * @param excludedCenters        centres de les portes descartades que s'han d'evitar (R57)
     * @param shortestKnownLapMeters per comptar les voltes de la proposta; {@code null} si no n'hi ha
     */
    public static Optional<GateProposal> propose(
        List<TelemetrySample> samples, List<StopInterval> stops, Polygon paddock, List<GeoPoint> excludedCenters,
        Double shortestKnownLapMeters, ProcessingProfile profile, ProcessingSettings settings
    ) {
        if (samples.size() < 2) return Optional.empty();
        PlanarProjection projection = PlanarProjection.around(samples.get(0).position());
        Vector[] raw = samples.stream().map(s -> projection.toPlane(s.position())).toArray(Vector[]::new);
        double[] rawTraveled = GateCrossingDetector.traveled(samples, raw);

        List<Vector> smooth = smoothed(samples, raw);
        double[] along = new double[smooth.size()];
        for (int k = 1; k < smooth.size(); k++) along[k] = along[k - 1] + smooth.get(k).minus(smooth.get(k - 1)).length();

        Map<Long, List<Double>> passes = new HashMap<>();
        for (int k = 0; k < smooth.size(); k++) passes.computeIfAbsent(cell(smooth.get(k)), c -> new ArrayList<>()).add(along[k]);
        Map<Long, List<Integer>> segmentsByCell = new HashMap<>();
        for (int i = 0; i + 1 < raw.length; i++) {
            segmentsByCell.computeIfAbsent(cell(raw[i]), c -> new ArrayList<>()).add(i);
            long other = cell(raw[i + 1]);
            if (other != cell(raw[i])) segmentsByCell.computeIfAbsent(other, c -> new ArrayList<>()).add(i);
        }

        List<Vector> excluded = excludedCenters.stream().map(projection::toPlane).toList();
        Vector first = raw[0];
        Vector last = raw[raw.length - 1];
        Candidate best = null;
        double total = along[along.length - 1];
        for (double d = 0; d <= total; d += CANDIDATE_STEP_METERS) {
            Vector center = at(smooth, along, d);
            long cell = cell(center);
            if (!crossedApart(passes.get(cell))) continue;
            Vector heading = at(smooth, along, Math.min(total, d + HEADING_HALF_SPAN_METERS))
                .minus(at(smooth, along, Math.max(0, d - HEADING_HALF_SPAN_METERS)));
            if (heading.length() < 1e-6) continue;
            if (excluded.stream().anyMatch(x -> x.minus(center).length() <= settings.gateDiscardRadiusMeters())) continue;
            GeoPoint centerGeo = projection.toGeo(center);
            if (paddock != null && (paddock.contains(centerGeo)
                || paddock.distanceToBoundaryMeters(centerGeo) < PADDOCK_MARGIN_METERS)) continue;

            Vector half = heading.unit().leftNormal().times(settings.gateProposalLineMeters() / 2);
            Vector left = center.plus(half);
            Vector right = center.minus(half);
            int[] counts = count(new Gate.OnPlane(left, right), raw, rawTraveled, neighbourSegments(segmentsByCell, cell), samples, profile, settings);
            boolean reverse = counts[1] > counts[0];
            int majority = Math.max(counts[0], counts[1]);
            if (majority < MIN_CROSSINGS) continue;
            double tieBreak = paddock != null
                ? paddock.distanceToBoundaryMeters(centerGeo)
                : center.minus(first).length() + center.minus(last).length();
            Candidate candidate = new Candidate(reverse ? right : left, reverse ? left : right, majority, tieBreak);
            if (best == null || candidate.crossings > best.crossings
                || (candidate.crossings == best.crossings && candidate.tieBreak < best.tieBreak)) {
                best = candidate;
            }
        }
        if (best == null) return Optional.empty();

        Gate line = Gate.of(projection.toGeo(best.left), projection.toGeo(best.right));
        NetworkLapTimer.Result timed = NetworkLapTimer.time(samples, new NetworkLapTimer.Context(line, null, paddock, null, shortestKnownLapMeters),
            stops, profile, settings);
        int crossings = (int) timed.crossings().stream().filter(c -> c.direction() == LapDirection.GATE).count();
        int laps = (int) timed.laps().stream().filter(l -> l.direction() == LapDirection.GATE).count();
        return Optional.of(new GateProposal(line.left(), line.right(), crossings, laps));
    }

    private record Candidate(Vector left, Vector right, int crossings, double tieBreak) {}

    /** {GATE, REVERSE} amb els rebots descartats, mirant només els trams donats. */
    private static int[] count(
        Gate.OnPlane gate, Vector[] raw, double[] traveled, List<Integer> segments, List<TelemetrySample> samples,
        ProcessingProfile profile, ProcessingSettings settings
    ) {
        int[] counts = new int[2];
        double lastCounted = Double.NEGATIVE_INFINITY;
        for (int i : segments) {
            Gate.Crossing crossing = gate.crossing(raw[i], raw[i + 1]);
            if (crossing == null) continue;
            double at = traveled[i] + crossing.fraction() * (traveled[i + 1] - traveled[i]);
            if (at - lastCounted < settings.crossingDebounceMeters()) continue;
            lastCounted = at;
            counts[crossing.forward() ? 0 : 1]++;
        }
        return counts;
    }

    private static List<Integer> neighbourSegments(Map<Long, List<Integer>> segmentsByCell, long cell) {
        int cx = (int) (cell >> 32);
        int cy = (int) cell;
        TreeSet<Integer> segments = new TreeSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                List<Integer> inCell = segmentsByCell.get(key(cx + dx, cy + dy));
                if (inCell != null) segments.addAll(inCell);
            }
        }
        return new ArrayList<>(segments);
    }

    private static boolean crossedApart(List<Double> along) {
        if (along == null || along.size() < 2) return false;
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (double a : along) {
            min = Math.min(min, a);
            max = Math.max(max, a);
        }
        return max - min > SEPARATION_METERS;
    }

    /** Una posició per segon, mitjana de les mostres a ±2,5 s. */
    private static List<Vector> smoothed(List<TelemetrySample> samples, Vector[] raw) {
        long[] time = samples.stream().mapToLong(TelemetrySample::timeMillis).toArray();
        List<Vector> out = new ArrayList<>();
        for (long t = time[0]; t <= time[time.length - 1]; t += 1000) {
            int from = OffRoadStopDetector.lowerBound(time, t - SMOOTHING_HALF_WINDOW_MILLIS);
            double sx = 0, sy = 0;
            int n = 0;
            for (int k = from; k < time.length && time[k] <= t + SMOOTHING_HALF_WINDOW_MILLIS; k++) {
                sx += raw[k].x();
                sy += raw[k].y();
                n++;
            }
            if (n > 0) out.add(new Vector(sx / n, sy / n));
        }
        return out;
    }

    private static Vector at(List<Vector> path, double[] along, double distance) {
        int lo = 0, hi = along.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (along[mid] <= distance) lo = mid; else hi = mid - 1;
        }
        if (lo >= path.size() - 1) return path.get(path.size() - 1);
        double span = along[lo + 1] - along[lo];
        double f = span <= 0 ? 0 : (distance - along[lo]) / span;
        return path.get(lo).plus(path.get(lo + 1).minus(path.get(lo)).times(f));
    }

    private static long cell(Vector v) {
        return key((int) Math.floor(v.x() / CELL_METERS), (int) Math.floor(v.y() / CELL_METERS));
    }

    private static long key(int x, int y) {
        return ((long) x << 32) | (y & 0xffffffffL);
    }
}
