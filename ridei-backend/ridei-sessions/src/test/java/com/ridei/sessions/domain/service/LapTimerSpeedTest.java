package com.ridei.sessions.domain.service;

import static com.ridei.sessions.domain.SpeedFixture.BACK_STRAIGHT;
import static com.ridei.sessions.domain.SpeedFixture.GEOMETRY;
import static com.ridei.sessions.domain.SpeedFixture.RING_METERS;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.SpeedFixture;
import com.ridei.sessions.domain.SpeedFixture.Ride;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTrace;
import com.ridei.sessions.domain.model.LapTrace.TracePoint;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

/** Rango de velocidad de punta a punta con {@link LapTimer#time}: vuelta, parada, traza y sesión. */
class LapTimerSpeedTest {

    @Test
    @DisplayName("El óvalo sintético se cronometra: tres vueltas válidas, en su sentido y con su rango")
    void fixtureSanity() {
        TimedRun run = time(SpeedFixture.ride(1).laps(3).lap(1, 80, 250).lap(2, 78, 248).lap(3, 75, 245).samples());

        assertThat(run.timing().reversedDirection()).isFalse();
        assertThat(run.timing().laps()).extracting(Lap::validity).containsOnly(LapValidity.VALID).hasSize(3);
        assertThat(run.timing().laps()).extracting(Lap::speed)
            .containsExactly(new SpeedRange(80, 250), new SpeedRange(78, 248), new SpeedRange(75, 245));
        assertThat(run.timing().laps()).extracting(Lap::hasStop).containsOnly(false);
        assertThat(run.timing().speedRange()).hasValue(new SpeedRange(75, 250));
    }

    @Test
    @DisplayName("VEL-04 — la muestra de precisión 30 m a 100 m/s no cuenta: máxima 216,0")
    void imprecisSampleIsDropped() {
        Ride ride = SpeedFixture.ride(1).laps(1).lap(1, 100, 216);
        List<TelemetrySample> samples = new ArrayList<>(ride.samples());
        int i = ride.indexAt(1, BACK_STRAIGHT - 60);
        TelemetrySample original = samples.get(i);
        samples.set(i, new TelemetrySample(original.timeMillis(), original.position(), 100.0, 30.0, null));

        Lap lap = time(samples).timing().lap(1).orElseThrow();

        assertThat(lap.speed().maxKmh()).isEqualTo(216.0);
    }

    @Test
    @DisplayName("VEL-05 — máxima 248,26 en una muestra y mínima 61,84 en un paso interpolado → (61,8–248,3), igual que la traza")
    void lapRangeIncludesInterpolatedCrossings() {
        TimedRun run = time(rideWithInterpolatedMinimum().samples());

        Lap lap = run.timing().lap(1).orElseThrow();
        assertThat(lap.speed()).isEqualTo(new SpeedRange(61.8, 248.3));
        assertThat(run.trace(1).orElseThrow().plausibleSpeedRange()).hasValue(lap.speed());
    }

    @Test
    @DisplayName("VEL-06 — una vuelta demasiado larga también tiene rango (12,0–241,5)")
    void invalidLapsHaveARange() {
        Ride ride = SpeedFixture.ride(1).laps(3).lap(1, 12, 241.5).lap(2, 30, 230).lap(3, 80, 250);
        // el GPS pasa por fuera de la meta (a la derecha) al acabar la vuelta 1: las vueltas 1 y 2 salen juntas
        int i = ride.indexAt(2, 0);
        ride.spec(i - 1).lateral(-20);
        ride.spec(i).lateral(-20);

        List<Lap> laps = time(ride.samples()).timing().laps();

        assertThat(laps).hasSize(2);
        assertThat(laps.get(0).validity()).isEqualTo(LapValidity.TOO_LONG);
        assertThat(laps.get(0).speed()).isEqualTo(new SpeedRange(12.0, 241.5));
    }

    @Test
    @DisplayName("VEL-07 — una muestra a 15,0 en la vuelta de salida no baja ninguna mínima de 70,0")
    void outLapDoesNotCount() {
        Ride ride = SpeedFixture.ride(1).laps(2).lap(1, 70, 250).lap(2, 70, 250);
        ride.spec(ride.indexAt(1, -200)).kmh(15.0);

        TimedRun run = time(ride.samples());

        assertThat(run.timing().laps()).allSatisfy(l -> assertThat(l.speed().minKmh()).isGreaterThanOrEqualTo(70.0));
        assertThat(run.timing().speedRange().orElseThrow().minKmh()).isGreaterThanOrEqualTo(70.0);
    }

    @Test
    @DisplayName("VEL-12 — la traza da 61,8 / 150,0 / 248,3 y su rango; la ideal con extremos 64,96 y 251,04 da (65,0–251,0)")
    void tracesRoundLikeTheRange() {
        Ride ride = rideWithInterpolatedMinimum();
        ride.spec(ride.indexAt(1, 30)).kmh(150.0);
        LapTrace trace = time(ride.samples()).trace(1).orElseThrow();

        assertThat(trace.points()).extracting(TracePoint::plausibleSpeedKmh).contains(61.8, 150.0, 248.3);
        assertThat(trace.plausibleSpeedRange()).hasValue(new SpeedRange(61.8, 248.3));

        // la vuelta 1 es más rápida en todos los sectores: la ideal se cose solo con ella
        TimedRun ideal = time(SpeedFixture.ride(1).laps(2).lap(1, 64.96, 251.04).lap(2, 50, 200).samples());
        assertThat(ideal.idealTrace().orElseThrow().plausibleSpeedRange()).hasValue(new SpeedRange(65.0, 251.0));
    }

    @Test
    @DisplayName("VEL-35 — un salto de GPS sin Doppler (200 m en 2 s) no es la máxima: 250,0")
    void gpsJumpIsNotTheMaximum() {
        Ride ride = SpeedFixture.ride(1).laps(1).lap(1, 150, 250);
        int j = ride.indexAt(1, BACK_STRAIGHT - 300);
        ride.jump(j, 360);

        TimedRun run = time(ride.samples());

        assertThat(run.timing().lap(1).orElseThrow().speed().maxKmh()).isEqualTo(250.0);
        assertThat(run.timing().speedRange().orElseThrow().maxKmh()).isEqualTo(250.0);
    }

    @Test
    @DisplayName("VEL-63 — el punto del pico no tiene velocidad y la traza tiene máxima 248,0")
    void spikeInTheTrace() {
        Ride ride = SpeedFixture.ride(1).laps(1).lap(1, 150, 248);
        int j = ride.indexAt(1, BACK_STRAIGHT - 300);
        ride.jump(j, 360);

        LapTrace trace = time(ride.samples()).trace(1).orElseThrow();

        TracePoint spike = trace.points().stream().filter(p -> p.speedKmh() == 360.0).findFirst().orElseThrow();
        assertThat(spike.plausibleSpeedKmh()).isNull();
        assertThat(trace.plausibleSpeedRange().orElseThrow().maxKmh()).isEqualTo(248.0);
    }

    @Test
    @DisplayName("VEL-36 — 40 s por debajo de 10 km/h: la vuelta sigue válida con (2,0–252,0) y parada; sesión (78,0–250,0)")
    void pitStopDoesNotCountForTheSession() {
        Ride ride = SpeedFixture.ride(1).laps(3).lap(1, 80, 250).lap(2, 78, 248).lap(3, 60, 252)
            .stop(3, 600, 41, 2.0);

        TimedRun run = time(ride.samples());

        Lap third = run.timing().lap(3).orElseThrow();
        assertThat(third.validity()).isEqualTo(LapValidity.VALID);
        assertThat(third.speed()).isEqualTo(new SpeedRange(2.0, 252.0));
        assertThat(third.hasStop()).isTrue();
        assertThat(run.timing().laps()).extracting(Lap::hasStop).containsExactly(false, false, true);
        assertThat(run.timing().speedRange()).hasValue(new SpeedRange(78.0, 250.0));
    }

    @Test
    @DisplayName("VEL-37 — tiradas de 5,0 s (sí), 4,9 s (no), 10,0 durante 8 s (no) y 9,96 durante 6 s (sí); sesión (6,0–248,0)")
    void stopLimits() {
        Ride ride = SpeedFixture.ride(10).laps(4)
            .lap(1, 60, 252).lap(2, 60, 245).lap(3, 60, 248).lap(4, 60, 251)
            .stop(1, 1400, 51, 4.0)
            .stop(2, 1400, 50, 6.0)
            .stop(3, 1400, 81, 10.0)
            .stop(4, 1400, 61, 9.96);

        for (List<TelemetrySample> samples : List.of(ride.samples(), SpeedFixture.throughFloat(ride.samples()))) {
            TimedRun run = time(samples);

            assertThat(run.timing().laps()).extracting(Lap::validity).containsOnly(LapValidity.VALID).hasSize(4);
            assertThat(run.timing().laps()).extracting(Lap::hasStop).containsExactly(true, false, false, true);
            assertThat(run.timing().speedRange()).hasValue(new SpeedRange(6.0, 248.0));
        }
    }

    @Test
    @DisplayName("VEL-53 — una tirada lenta de 6 s que cruza la meta: las vueltas 1 y 2 tienen parada; sesión (80,0–245,0)")
    void stopAcrossTheFinishLine() {
        // 7 muestras a 5 km/h (1,39 m/s) durante 6 s: la meta queda a los 3 s
        Ride ride = SpeedFixture.ride(1).laps(3).lap(1, 60, 250).lap(2, 60, 249).lap(3, 80, 245)
            .stop(1, RING_METERS - 3 * 5 / 3.6, 7, 5.0);

        TimedRun run = time(ride.samples());

        assertThat(run.timing().laps()).extracting(Lap::validity).containsOnly(LapValidity.VALID).hasSize(3);
        assertThat(run.timing().laps()).extracting(Lap::hasStop).containsExactly(true, true, false);
        assertThat(run.timing().speedRange()).hasValue(new SpeedRange(80.0, 245.0));
    }

    @Test
    @DisplayName("VEL-59 — posición repetida 30 s sin Doppler: parada real en la tercera vuelta; sesión (78,0–250,0)")
    void frozenGpsIsARealStop() {
        Ride ride = SpeedFixture.ride(1).laps(3).lap(1, 80, 250).lap(2, 78, 248).lap(3, 60, 249)
            .frozenStop(3, 600, 31);

        TimedRun run = time(ride.samples());

        Lap third = run.timing().lap(3).orElseThrow();
        assertThat(third.validity()).isEqualTo(LapValidity.VALID);
        assertThat(third.speed()).isEqualTo(new SpeedRange(0.0, 249.0));
        assertThat(run.timing().laps()).extracting(Lap::hasStop).containsExactly(false, false, true);
        assertThat(run.timing().speedRange()).hasValue(new SpeedRange(78.0, 250.0));
    }

    @Test
    @DisplayName("VEL-60 — 2 s lentos antes de la meta y 20 s en la vuelta de entrada, con un pico en medio: la vuelta 2 tiene parada")
    void stopContinuingIntoTheInLap() {
        // 23 muestras a 6 km/h (1,67 m/s): las 2 primeras antes de la meta, el resto ya en la vuelta de entrada
        Ride ride = SpeedFixture.ride(1).laps(2).lap(1, 80, 250).lap(2, 60, 248)
            .stop(2, RING_METERS - 2 * 6 / 3.6 - 0.5, 23, 6.0);
        ride.jump(ride.stopStart(0) + 12, 360);

        TimedRun run = time(ride.samples());

        assertThat(run.timing().laps()).extracting(Lap::validity).containsOnly(LapValidity.VALID).hasSize(2);
        assertThat(run.timing().lap(2).orElseThrow().speed()).isEqualTo(new SpeedRange(6.0, 248.0));
        assertThat(run.timing().laps()).extracting(Lap::hasStop).containsExactly(false, true);
        assertThat(run.timing().speedRange()).hasValue(new SpeedRange(80.0, 250.0));
    }

    @Test
    @DisplayName("VEL-60 — el pico se salta y no corta la tirada: dos mitades de 3 s y 2 s forman una parada de 6 s")
    void spikeDoesNotSplitTheStop() {
        // 7 muestras a 6 km/h: la meta entre la 3.ª y la 4.ª; el salto en la 5.ª.
        // Si el pico cortara la tirada quedarían 3 s (0–3) y 1 s (5–6), ninguna parada.
        Ride ride = SpeedFixture.ride(1).laps(2).lap(1, 80, 250).lap(2, 60, 248)
            .stop(2, RING_METERS - 2 * 6 / 3.6 - 0.5, 7, 6.0);
        ride.jump(ride.stopStart(0) + 4, 360);

        TimedRun run = time(ride.samples());

        assertThat(run.timing().laps()).extracting(Lap::validity).containsOnly(LapValidity.VALID).hasSize(2);
        assertThat(run.timing().laps()).extracting(Lap::hasStop).containsExactly(false, true);
        assertThat(run.timing().speedRange()).hasValue(new SpeedRange(80.0, 250.0));
    }

    // ── Ayudas ─────────────────────────────────────────────────────────────────────────

    private static TimedRun time(List<TelemetrySample> samples) {
        return LapTimer.time(Telemetry.recorded(samples), GEOMETRY);
    }

    /**
     * Una vuelta con máxima 248,26 en la recta de enfrente y mínima 61,84 en el paso por meta del
     * inicio: las dos muestras de alrededor, a 10 m de la línea, van a 50,0 y 73,68 km/h.
     */
    private static Ride rideWithInterpolatedMinimum() {
        Ride ride = SpeedFixture.ride(1).laps(1).lap(1, 70, 248.26);
        int i = ride.indexAt(1, 0);
        ride.spec(i - 1).at(-10).kmh(50.0);
        ride.spec(i).at(10).kmh(73.68);
        return ride;
    }
}
