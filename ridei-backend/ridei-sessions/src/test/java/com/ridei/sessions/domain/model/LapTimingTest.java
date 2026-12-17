package com.ridei.sessions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Rango de velocidad de la sesión a partir de vueltas construidas a mano. */
class LapTimingTest {

    private static final Instant START = Instant.parse("2026-06-10T09:00:00Z");

    @Test
    @DisplayName("VEL-08 — solo cuentan las vueltas válidas: (80–250), (75,5–248,3) y una no válida (3–260) → (75,5–250,0)")
    void onlyValidLapsCount() {
        LapTiming timing = timing(
            lap(1, LapValidity.VALID, range(80, 250), false),
            lap(2, LapValidity.VALID, range(75.5, 248.3), false),
            lap(3, LapValidity.TOO_LONG, range(3, 260), false));

        assertThat(timing.speedRange()).hasValue(range(75.5, 250.0));
    }

    @Test
    @DisplayName("VEL-09 — sin ninguna vuelta válida no hay rango de sesión")
    void noValidLaps() {
        LapTiming timing = timing(
            lap(1, LapValidity.TOO_SHORT, range(80, 250), false),
            lap(2, LapValidity.GPS_GAP, range(75, 248), false));

        assertThat(timing.speedRange()).isEmpty();
    }

    @Test
    @DisplayName("VEL-25 — vueltas válidas sin rango → rango de sesión vacío")
    void validLapsWithoutRange() {
        LapTiming timing = timing(
            lap(1, LapValidity.VALID, null, null),
            lap(2, LapValidity.VALID, null, null));

        assertThat(timing.speedRange()).isEmpty();
    }

    @Test
    @DisplayName("VEL-37 — solo las vueltas sin parada (B y C) dan el rango de la sesión: (6,0–248,0)")
    void lapsWithAStopDoNotCount() {
        LapTiming timing = timing(
            lap(1, LapValidity.VALID, range(4, 252), true),
            lap(2, LapValidity.VALID, range(6, 245), false),
            lap(3, LapValidity.VALID, range(10, 248), false),
            lap(4, LapValidity.VALID, range(10, 251), true));

        assertThat(timing.speedRange()).hasValue(range(6.0, 248.0));
    }

    @Test
    @DisplayName("VEL-38 — todas las válidas con parada → sin rango de sesión; cada vuelta conserva el suyo")
    void allValidLapsWithAStop() {
        LapTiming timing = timing(
            lap(1, LapValidity.VALID, range(2, 250), true),
            lap(2, LapValidity.VALID, range(3, 248), true),
            lap(3, LapValidity.TOO_LONG, range(70, 240), false));

        assertThat(timing.speedRange()).isEmpty();
        assertThat(timing.laps()).extracting(Lap::speed).containsExactly(range(2, 250), range(3, 248), range(70, 240));
    }

    @Test
    @DisplayName("Una vuelta con parada desconocida (antigua, hasStop nulo) cuenta como sin parada")
    void unknownStopCounts() {
        LapTiming timing = timing(
            lap(1, LapValidity.VALID, range(80, 250), null),
            lap(2, LapValidity.VALID, range(2, 249), null));

        assertThat(timing.speedRange()).hasValue(range(2, 250));
    }

    private static LapTiming timing(Lap... laps) {
        return new LapTiming(List.of(laps), 1, false);
    }

    private static Lap lap(int number, LapValidity validity, SpeedRange speed, Boolean hasStop) {
        return new Lap(number, START.plusSeconds(120L * number), 112_000, List.of(112_000L), 4000, validity, speed, hasStop);
    }

    private static SpeedRange range(double min, double max) {
        return new SpeedRange(min, max);
    }
}
