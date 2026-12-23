package com.ridei.sessions.domain.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.PaddockTrip;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.service.GateCrossingDetector.Crossing;

/**
 * Voltes d'una sessió de xarxa (R26–R29, R53, R68, R69 F1; pla §0.5).
 *
 * <ul>
 *   <li>Una volta va d'un creuament al següent del mateix sentit; els de l'altre sentit no
 *       tallen i formen les seves voltes ({@code REVERSE}).</li>
 *   <li>Un tros entre creuaments és una <b>anada al paddock</b> si (a) no s'allunya mai més de
 *       {@code paddockTripMaxFromGateMeters} de la porta, (b) fa menys de
 *       {@code paddockTripLapRatio} de la volta més curta coneguda, o (c) té una visita al paddock
 *       i la distància fora del paddock és per sota d'aquell mateix llindar.</li>
 *   <li>Validesa (F1): {@code GPS_GAP} sense temps si algun creuament és "sense temps";
 *       {@code startedAt} nul si ho és el d'inici.</li>
 *   <li>{@code hasStop} si alguna parada es creua amb la volta, i {@code netTimeMillis} = temps
 *       − la part de les parades que hi cau dins (R28).</li>
 * </ul>
 */
public final class NetworkLapTimer {

    private NetworkLapTimer() {}

    /**
     * @param gate                  {@code null}: sense porta no hi ha voltes (R26)
     * @param shortestKnownLapMeters volta {@code VALID} més curta de la pista; {@code null} si no n'hi ha cap
     */
    public record Context(Gate gate, GateStatus gateStatus, Polygon paddock, Polygon perimeter, Double shortestKnownLapMeters) {}

    public record Result(List<Lap> laps, List<PaddockTrip> paddockTrips, List<Crossing> crossings) {
        public static final Result EMPTY = new Result(List.of(), List.of(), List.of());
    }

    public static Result time(
        List<TelemetrySample> samples, Context context, List<StopInterval> stops, ProcessingProfile profile, ProcessingSettings settings
    ) {
        if (context.gate() == null || samples.size() < 2) return Result.EMPTY;
        List<Crossing> crossings = GateCrossingDetector.detect(samples, context.gate(), profile, settings);
        PlanarProjection projection = PlanarProjection.around(context.gate().left());
        Vector[] plane = samples.stream().map(s -> projection.toPlane(s.position())).toArray(Vector[]::new);
        double[] traveled = GateCrossingDetector.traveled(samples, plane);
        Gate.OnPlane gate = context.gate().onPlane(projection);
        double shortest = context.shortestKnownLapMeters() != null ? context.shortestKnownLapMeters() : settings.defaultShortestLapMeters();
        double tripThreshold = settings.paddockTripLapRatio() * shortest;

        record Candidate(Crossing from, Crossing to) {}
        List<Candidate> candidates = new ArrayList<>();
        for (LapDirection direction : LapDirection.values()) {
            List<Crossing> same = crossings.stream().filter(c -> c.direction() == direction).toList();
            for (int k = 1; k < same.size(); k++) candidates.add(new Candidate(same.get(k - 1), same.get(k)));
        }
        candidates.sort(Comparator.comparingLong(c -> c.from().timeMillis()));

        List<Lap> laps = new ArrayList<>();
        List<PaddockTrip> trips = new ArrayList<>();
        for (Candidate c : candidates) {
            int first = c.from().segment() + 1;
            int last = c.to().segment();
            double distance = c.to().traveledMeters() - c.from().traveledMeters();
            if (isPaddockTrip(samples, plane, traveled, first, last, gate, context.paddock(), distance, tripThreshold, settings)) {
                long duration = c.to().timeMillis() - c.from().timeMillis();
                if (duration > 0) trips.add(new PaddockTrip(Instant.ofEpochMilli(c.from().timeMillis()), duration));
                continue;
            }
            laps.add(lap(laps.size() + 1, c.from(), c.to(), distance, samples, first, last, context, stops));
        }
        return new Result(List.copyOf(laps), List.copyOf(trips), crossings);
    }

    private static Lap lap(
        int number, Crossing from, Crossing to, double distance, List<TelemetrySample> samples, int first, int last,
        Context context, List<StopInterval> stops
    ) {
        boolean timeless = from.timeless() || to.timeless();
        Instant startedAt = from.timeless() ? null : Instant.ofEpochMilli(from.timeMillis());
        Long duration = timeless ? null : to.timeMillis() - from.timeMillis();
        if (duration != null && duration <= 0) {
            duration = null;
            timeless = true;
        }
        boolean hasStop = stops.stream().anyMatch(s -> s.overlaps(from.timeMillis(), to.timeMillis()));
        Long net = null;
        if (hasStop && duration != null) {
            long stopped = stops.stream().mapToLong(s -> s.overlapMillis(from.timeMillis(), to.timeMillis())).sum();
            net = Math.max(0, duration - stopped);
        }
        Boolean outside = null;
        if (context.perimeter() != null) {
            outside = false;
            for (int i = first; i <= last; i++) {
                if (!context.perimeter().contains(samples.get(i).position())) {
                    outside = true;
                    break;
                }
            }
        }
        return Lap.network(number, startedAt, duration, distance, timeless ? LapValidity.GPS_GAP : LapValidity.VALID,
            null, hasStop, net, from.direction(), outside, context.gateStatus());
    }

    private static boolean isPaddockTrip(
        List<TelemetrySample> samples, Vector[] plane, double[] traveled, int first, int last, Gate.OnPlane gate,
        Polygon paddock, double distance, double threshold, ProcessingSettings settings
    ) {
        boolean nearGate = true;
        for (int i = first; i <= last && nearGate; i++) {
            if (Polygon.distanceToSegment(plane[i], gate.left(), gate.right()) > settings.paddockTripMaxFromGateMeters()) nearGate = false;
        }
        if (nearGate) return true;
        if (distance < threshold) return true;
        if (paddock == null || !hasPaddockVisit(samples, first, last, paddock, settings)) return false;
        double outside = 0;
        for (int i = Math.max(1, first); i <= last + 1 && i < samples.size(); i++) {
            if (!paddock.contains(samples.get(i).position()) || !paddock.contains(samples.get(i - 1).position())) {
                outside += traveled[i] - traveled[i - 1];
            }
        }
        return outside < threshold;
    }

    /**
     * Visita al paddock (R68): ≥ {@code paddockVisitMinMillis} seguits amb les mostres a més de
     * {@code paddockVisitInsetMeters} dins del polígon, admetent fins a
     * {@code paddockVisitToleratedSamples} mostres seguides que no ho compleixin.
     */
    static boolean hasPaddockVisit(List<TelemetrySample> samples, int first, int last, Polygon paddock, ProcessingSettings settings) {
        Long runStart = null;
        long runEnd = 0;
        int misses = 0;
        for (int i = first; i <= last; i++) {
            TelemetrySample s = samples.get(i);
            boolean deepInside = paddock.contains(s.position())
                && paddock.distanceToBoundaryMeters(s.position()) > settings.paddockVisitInsetMeters();
            if (deepInside) {
                if (runStart == null) runStart = s.timeMillis();
                runEnd = s.timeMillis();
                misses = 0;
                if (runEnd - runStart >= settings.paddockVisitMinMillis()) return true;
            } else if (runStart != null && ++misses > settings.paddockVisitToleratedSamples()) {
                runStart = null;
                misses = 0;
            }
        }
        return false;
    }
}
