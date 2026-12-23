package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.MoiaFixture.Altitude;
import com.ridei.sessions.domain.MoiaFixture.Leg;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.PaddockTrip;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.service.NetworkLapTimer.Context;
import com.ridei.sessions.domain.service.NetworkLapTimer.Result;

class NetworkLapTimerTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();
    private static final Gate GATE = Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT);
    private static final Polygon PADDOCK = Polygon.of(MoiaFixture.PADDOCK);
    private static final Polygon WIDE_PERIMETER = rectangle(-3000, -2000, 500, 2000);

    /** Volta de 10 km que surt de la porta cap al nord i hi torna des del sud, a l'oest del paddock. */
    private static final Vector P = new Vector(0, 0);
    private static final List<Vector> LOOP = List.of(P, new Vector(0, 1250), new Vector(-2500, 1250), new Vector(-2500, -1250),
        new Vector(0, -1250), P);
    /** 10 km en 1620 s: 6,17 m/s. */
    private static final double SPEED = 10_000 / 1620.0;

    private static Polygon rectangle(double x0, double y0, double x1, double y1) {
        return Polygon.of(List.of(MoiaFixture.at(x0, y0), MoiaFixture.at(x1, y0), MoiaFixture.at(x1, y1), MoiaFixture.at(x0, y1)));
    }

    private static Leg ride(List<Vector> path) {
        return Leg.moving(path, Math.round(MoiaFixture.pathLength(path) / SPEED));
    }

    private static Leg leadIn() {
        return ride(List.of(new Vector(0, -200), P));
    }

    private static Leg leadOut() {
        return ride(List.of(P, new Vector(0, 200)));
    }

    /** Tros del recorregut {@code path} entre {@code from} i {@code to} metres des del començament. */
    private static List<Vector> part(List<Vector> path, double from, double to) {
        List<Vector> out = new ArrayList<>();
        out.add(MoiaFixture.pointAt(path, from));
        double walked = 0;
        for (int i = 1; i < path.size(); i++) {
            walked += path.get(i).minus(path.get(i - 1)).length();
            if (walked > from && walked < to) out.add(path.get(i));
        }
        out.add(MoiaFixture.pointAt(path, to));
        return out;
    }

    private static List<TelemetrySample> usable(List<TelemetrySample> raw) {
        return Telemetry.reconstitute(Telemetry.recorded(raw).samples()).samples().stream().filter(ProcessingProfile.OFF_ROAD::accepts).toList();
    }

    private static Result time(List<TelemetrySample> raw, Context context) {
        List<TelemetrySample> samples = usable(raw);
        List<StopInterval> stops = OffRoadStopDetector.detect(samples, List.of(), ProcessingProfile.OFF_ROAD, SETTINGS);
        return NetworkLapTimer.time(samples, context, stops, ProcessingProfile.OFF_ROAD, SETTINGS);
    }

    private static Context context(Polygon paddock, Polygon perimeter, Double shortestLap) {
        return new Context(GATE, GateStatus.VERIFIED, paddock, perimeter, shortestLap);
    }

    @Test
    @DisplayName("END-02 — Moià: 3 voltes de 26:00, 31:00 i 25:00, sense parada; 10:59–11:09 és una anada al paddock")
    void moiaLaps() {
        Result result = time(MoiaFixture.session(Altitude.NONE), context(PADDOCK, Polygon.of(MoiaFixture.PERIMETER), null));

        assertThat(result.laps()).hasSize(3);
        assertThat(result.laps()).extracting(Lap::durationMillis)
            .satisfiesExactly(
                d -> assertThat(d).isCloseTo(26 * 60_000L, within(2_000L)),
                d -> assertThat(d).isCloseTo(31 * 60_000L, within(2_000L)),
                d -> assertThat(d).isCloseTo(25 * 60_000L, within(2_000L)));
        assertThat(result.laps()).allSatisfy(lap -> {
            assertThat(lap.hasStop()).isFalse();
            assertThat(lap.direction()).isEqualTo(LapDirection.GATE);
            assertThat(lap.validity()).isEqualTo(LapValidity.VALID);
            assertThat(lap.gateStatus()).isEqualTo(GateStatus.VERIFIED);
            assertThat(lap.sectorMillis()).isEmpty();
        });
        assertThat(result.laps().get(0).startedAt().toEpochMilli()).isCloseTo(MoiaFixture.at("10:02:00").toEpochMilli(), within(2_000L));
        assertThat(result.paddockTrips()).hasSize(1);
        PaddockTrip trip = result.paddockTrips().get(0);
        assertThat(trip.startedAt().toEpochMilli()).isCloseTo(MoiaFixture.at("10:59:00").toEpochMilli(), within(2_000L));
        assertThat(trip.durationMillis()).isCloseTo(10 * 60_000L, within(2_000L));
    }

    @Test
    @DisplayName("END-08 — volta de 30:00 amb una parada de 3:00: amb parada i temps net de 27:00; una parada que comença 1:00 abans de la porta només resta 1:00")
    void lapsWithStops() {
        List<Leg> legs = new ArrayList<>();
        legs.add(leadIn());
        legs.add(ride(part(LOOP, 0, 5_000)));
        legs.add(Leg.still(MoiaFixture.pointAt(LOOP, 5_000), 180));
        legs.add(ride(part(LOOP, 5_000, 10_000)));
        legs.add(ride(part(LOOP, 0, 10_000 - 5.5)));
        legs.add(Leg.still(new Vector(0, -5.5), 60));
        legs.add(Leg.moving(List.of(new Vector(0, -5.5), new Vector(0, 5.5)), 1));
        legs.add(Leg.still(new Vector(0, 5.5), 179));
        legs.add(ride(List.of(new Vector(0, 5.5), new Vector(0, 200))));

        Result result = time(MoiaFixture.generate(legs, Altitude.NONE, 8), context(null, WIDE_PERIMETER, null));

        assertThat(result.laps()).hasSize(2);
        Lap first = result.laps().get(0);
        assertThat(first.durationMillis()).isCloseTo(30 * 60_000L, within(2_000L));
        assertThat(first.hasStop()).isTrue();
        assertThat(first.netTimeMillis()).isCloseTo(27 * 60_000L, within(10_000L));
        Lap second = result.laps().get(1);
        assertThat(second.hasStop()).isTrue();
        assertThat(second.durationMillis() - second.netTimeMillis()).isCloseTo(60_000L, within(10_000L));
    }

    @Test
    @DisplayName("END-09 — sense porta no hi ha voltes")
    void noGateNoLaps() {
        Result result = time(MoiaFixture.session(Altitude.NONE),
            new Context(null, null, PADDOCK, Polygon.of(MoiaFixture.PERIMETER), null));

        assertThat(result.laps()).isEmpty();
        assertThat(result.paddockTrips()).isEmpty();
    }

    @Test
    @DisplayName("END-35 — 3 km fora del perímetre compten al temps i a la distància de la volta, i la volta queda marcada")
    void outsidePerimeter() {
        List<Leg> legs = List.of(leadIn(), ride(LOOP), leadOut());

        Result result = time(MoiaFixture.generate(legs, Altitude.NONE, 35), context(null, rectangle(-2250, -2000, 500, 2000), null));

        assertThat(result.laps()).hasSize(1);
        Lap lap = result.laps().get(0);
        assertThat(lap.outsidePerimeter()).isTrue();
        assertThat(lap.durationMillis()).isCloseTo(1_620_000L, within(2_000L));
        assertThat(lap.distanceMeters()).isCloseTo(10_000, within(300.0));
    }

    @Test
    @DisplayName("R53 — sense perímetre, la volta no diu si passa per fora")
    void noPerimeter() {
        Result result = time(MoiaFixture.generate(List.of(leadIn(), ride(LOOP), leadOut()), Altitude.NONE, 53), context(null, null, null));

        assertThat(result.laps()).singleElement().satisfies(lap -> assertThat(lap.outsidePerimeter()).isNull());
    }

    @Test
    @DisplayName("END-55 — dues voltes S→N i dues al revés: 2 voltes GATE i 2 REVERSE")
    void bothDirections() {
        List<Vector> reverse = new ArrayList<>(LOOP);
        java.util.Collections.reverse(reverse);
        List<Leg> legs = List.of(leadIn(), ride(LOOP), ride(LOOP), leadOut(), ride(List.of(new Vector(0, 200), P)),
            ride(reverse), ride(reverse), ride(List.of(P, new Vector(0, -200))));

        Result result = time(MoiaFixture.generate(legs, Altitude.NONE, 55), context(null, WIDE_PERIMETER, null));

        assertThat(result.laps()).extracting(Lap::direction)
            .containsExactly(LapDirection.GATE, LapDirection.GATE, LapDirection.REVERSE, LapDirection.REVERSE);
        assertThat(result.laps()).extracting(Lap::number).containsExactly(1, 2, 3, 4);
    }

    @Test
    @DisplayName("END-56 a/b — parada de 5 min a 80 m de la porta després de 10 km: volta amb parada; 10 min dins d'un paddock gran i 200 m fora: anada al paddock")
    void lapOrPaddockTrip() {
        Polygon bigPaddock = rectangle(7, -400, 800, 400);
        List<Vector> paddockTour = List.of(P, new Vector(0, 15), new Vector(100, 15), new Vector(100, 300), new Vector(700, 300),
            new Vector(700, -300), new Vector(100, -300), new Vector(100, -15), new Vector(0, -15), new Vector(0, -100),
            new Vector(0, -15), P);
        List<Leg> legs = List.of(
            leadIn(),
            Leg.moving(paddockTour, 600),
            ride(part(LOOP, 0, 10_000 - 80)),
            Leg.still(new Vector(0, -80), 300),
            ride(List.of(new Vector(0, -80), P)),
            leadOut());

        Result result = time(MoiaFixture.generate(legs, Altitude.NONE, 56), context(bigPaddock, WIDE_PERIMETER, 10_000.0));

        assertThat(result.paddockTrips()).hasSize(1);
        assertThat(result.paddockTrips().get(0).durationMillis()).isCloseTo(600_000L, within(2_000L));
        assertThat(result.laps()).singleElement().satisfies(lap -> {
            assertThat(lap.hasStop()).isTrue();
            assertThat(lap.validity()).isEqualTo(LapValidity.VALID);
        });
    }

    @Test
    @DisplayName("END-56 c — una sola mostra 4 m dins del paddock a mig recorregut: és volta i no hi ha visita al paddock")
    void singleSampleInsidePaddockIsNotAVisit() {
        Polygon sidePaddock = rectangle(-2600, -50, -2510, 50);
        List<TelemetrySample> raw = new ArrayList<>(MoiaFixture.generate(List.of(leadIn(), ride(LOOP), leadOut()), Altitude.NONE, 57));
        int nearest = 0;
        for (int i = 0; i < raw.size(); i++) {
            if (MoiaFixture.PLANE.toPlane(raw.get(i).position()).minus(new Vector(-2500, 0)).length()
                < MoiaFixture.PLANE.toPlane(raw.get(nearest).position()).minus(new Vector(-2500, 0)).length()) nearest = i;
        }
        TelemetrySample s = raw.get(nearest);
        raw.set(nearest, new TelemetrySample(s.timeMillis(), MoiaFixture.at(-2514, 0), s.speedMps(), 8.0, null, null, null, null));

        Result result = time(raw, context(sidePaddock, WIDE_PERIMETER, 10_000.0));

        assertThat(result.laps()).hasSize(1);
        assertThat(result.paddockTrips()).isEmpty();
    }

    @Test
    @DisplayName("END-57 a — forat de 20 s just a la porta: el creuament s'interpola i les voltes són vàlides")
    void shortGapAtTheGate() {
        Result result = time(gapAtGate(20), context(null, WIDE_PERIMETER, null));

        assertThat(result.laps()).hasSize(2);
        assertThat(result.laps()).allSatisfy(lap -> {
            assertThat(lap.validity()).isEqualTo(LapValidity.VALID);
            assertThat(lap.durationMillis()).isCloseTo(1_620_000L, within(2_000L));
        });
    }

    @Test
    @DisplayName("END-57 b — forat de 45 s just a la porta: les dues voltes del creuament no són vàlides i no tenen temps")
    void longGapAtTheGate() {
        Result result = time(gapAtGate(45), context(null, WIDE_PERIMETER, null));

        assertThat(result.laps()).hasSize(2);
        Lap before = result.laps().get(0);
        Lap after = result.laps().get(1);
        assertThat(before.validity()).isEqualTo(LapValidity.GPS_GAP);
        assertThat(before.durationMillis()).isNull();
        assertThat(before.startedAt()).isNotNull();
        assertThat(after.validity()).isEqualTo(LapValidity.GPS_GAP);
        assertThat(after.durationMillis()).isNull();
        assertThat(after.startedAt()).isNull();
        assertThat(before.isValid()).isFalse();
    }

    /** Dues voltes amb un forat de {@code seconds} centrat a la porta entre la primera i la segona. */
    private static List<TelemetrySample> gapAtGate(long seconds) {
        double half = SPEED * seconds / 2;
        List<Leg> legs = List.of(
            leadIn(),
            ride(part(LOOP, 0, 10_000 - half)),
            Leg.gap(List.of(new Vector(0, -half), new Vector(0, half)), seconds),
            ride(part(LOOP, half, 10_000)),
            leadOut());
        return MoiaFixture.generate(legs, Altitude.NONE, 57 + seconds);
    }
}
