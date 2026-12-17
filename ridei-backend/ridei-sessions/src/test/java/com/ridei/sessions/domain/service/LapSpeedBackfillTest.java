package com.ridei.sessions.domain.service;

import static com.ridei.sessions.domain.SpeedFixture.GEOMETRY;
import static com.ridei.sessions.domain.SpeedFixture.START_MILLIS;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToDoubleFunction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.SpeedFixture;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

/** Omplert de la velocidad de vueltas antiguas sin volver a cronometrar (R14, C6). */
class LapSpeedBackfillTest {

    @Test
    @DisplayName("VEL-13 — tiempos y validez intactos; la segunda vuelta sale de sus instantes guardados: (70,0–245,0)")
    void fillsFromTheSavedInstants() {
        long start2 = 5_210 + 112_340;
        long end2 = start2 + 111_900;
        // 10 Hz; los instantes guardados caen a mitad de camino entre dos muestras
        Telemetry telemetry = straight(100, 5_210 + 112_340 + 111_900 + 113_010 + 2_000, t -> {
            if (t == start2 - 50) return 60;
            if (t == start2 + 50) return 80;
            if (t == end2 - 50) return 240;
            if (t == end2 + 50) return 250;
            return 150;
        });
        LapTiming old = new LapTiming(List.of(
            oldLap(1, 5_210, 112_340, null, null),
            oldLap(2, start2, 111_900, null, null),
            oldLap(3, end2, 113_010, null, null)), 1, false);

        LapTiming filled = LapSpeedBackfill.fill(old, telemetry, GEOMETRY);

        assertThat(filled.laps()).hasSize(3);
        for (int k = 0; k < 3; k++) {
            Lap before = old.laps().get(k);
            Lap after = filled.laps().get(k);
            assertThat(after.number()).isEqualTo(before.number());
            assertThat(after.startedAt()).isEqualTo(before.startedAt());
            assertThat(after.durationMillis()).isEqualTo(before.durationMillis());
            assertThat(after.sectorMillis()).isEqualTo(before.sectorMillis());
            assertThat(after.distanceMeters()).isEqualTo(before.distanceMeters());
            assertThat(after.validity()).isEqualTo(before.validity());
            assertThat(after.speed()).isNotNull();
            assertThat(after.hasStop()).isFalse();
        }
        assertThat(filled.laps()).extracting(Lap::durationMillis).containsExactly(112_340L, 111_900L, 113_010L);
        assertThat(filled.lap(2).orElseThrow().speed()).isEqualTo(new SpeedRange(70.0, 245.0));
    }

    @Test
    @DisplayName("VEL-54 — la vuelta con rango no se toca; las otras dos: (3,0–252,0) con parada y (78,0–248,0) sin; sesión (2,0–250,0)")
    void fillsOnlyLapsWithoutRange() {
        // 1 Hz; vuelta 1 de 0 a 100 s, vuelta 2 de 100 a 200 s y vuelta 3 de 200 a 300 s
        Telemetry telemetry = straight(1_000, 302_000, t -> {
            long s = t / 1000;
            if (s >= 40 && s < 50) return 2;     // parada de la vuelta 1, ya calculada antes de la v0.3
            if (s >= 130 && s < 140) return 3;   // parada de 9 s en la vuelta 2
            if (s == 160) return 252;
            if (s == 230) return 78;
            if (s == 260) return 248;
            return 150;
        });
        Lap first = oldLap(1, 0, 100_000, new SpeedRange(2.0, 250.0), null);
        LapTiming old = new LapTiming(List.of(
            first,
            oldLap(2, 100_000, 100_000, null, null),
            oldLap(3, 200_000, 100_000, null, null)), 1, false);

        LapTiming filled = LapSpeedBackfill.fill(old, telemetry, GEOMETRY);

        assertThat(filled.lap(1).orElseThrow()).isEqualTo(first);
        assertThat(filled.lap(2).orElseThrow().speed()).isEqualTo(new SpeedRange(3.0, 252.0));
        assertThat(filled.lap(2).orElseThrow().hasStop()).isTrue();
        assertThat(filled.lap(3).orElseThrow().speed()).isEqualTo(new SpeedRange(78.0, 248.0));
        assertThat(filled.lap(3).orElseThrow().hasStop()).isFalse();
        assertThat(filled.speedRange()).hasValue(new SpeedRange(2.0, 250.0));
    }

    @Test
    @DisplayName("Sin ninguna vuelta pendiente devuelve el mismo cronometraje")
    void nothingToFill() {
        Telemetry telemetry = straight(1_000, 30_000, t -> 150);
        LapTiming timing = new LapTiming(List.of(oldLap(1, 0, 20_000, new SpeedRange(150, 150), false)), 1, false);

        assertThat(LapSpeedBackfill.fill(timing, telemetry, GEOMETRY)).isSameAs(timing);
    }

    /** Muestras Doppler en línea recta, cada {@code stepMillis}, con la velocidad que da {@code kmh} (instante relativo). */
    private static Telemetry straight(long stepMillis, long untilMillis, LongToDoubleFunction kmh) {
        List<TelemetrySample> samples = new ArrayList<>();
        double x = 0;
        double previous = kmh.applyAsDouble(0);
        for (long t = 0; t <= untilMillis; t += stepMillis) {
            double v = kmh.applyAsDouble(t);
            if (t > 0) x += (previous + v) / 2 / 3.6 * stepMillis / 1000.0;
            samples.add(SpeedFixture.sample(t, x, 0, v));
            previous = v;
        }
        return Telemetry.reconstitute(samples);
    }

    private static Lap oldLap(int number, long startOffset, long duration, SpeedRange speed, Boolean hasStop) {
        return new Lap(number, Instant.ofEpochMilli(START_MILLIS + startOffset), duration, List.of(duration),
            4_000, LapValidity.VALID, speed, hasStop);
    }
}
