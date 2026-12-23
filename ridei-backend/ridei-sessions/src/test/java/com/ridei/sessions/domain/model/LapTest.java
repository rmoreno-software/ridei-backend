package com.ridei.sessions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LapTest {

    private static final Instant T0 = Instant.parse("2026-06-14T08:00:00Z");

    @Test
    @DisplayName("END-42 — una volta de xarxa porta sentit, estat de la porta i origen GPS, sense sectors")
    void networkLapCarriesItsFields() {
        Lap lap = Lap.network(1, T0, 600_000L, 10_000, LapValidity.VALID, null, true, 540_000L,
            LapDirection.GATE, false, GateStatus.PENDING_REVIEW);

        assertThat(lap.sectorMillis()).isEmpty();
        assertThat(lap.source()).isEqualTo(LapSource.GPS);
        assertThat(lap.isValid()).isTrue();
        assertThat(lap.hasAllSectors()).isFalse();
    }

    @Test
    @DisplayName("R69 — una volta de xarxa sense temps no és vàlida ni té final")
    void networkLapWithoutTimeIsNotValid() {
        Lap lap = Lap.network(2, null, null, 9_000, LapValidity.GPS_GAP, null, false, null,
            LapDirection.REVERSE, null, GateStatus.VERIFIED);

        assertThat(lap.isValid()).isFalse();
        assertThat(lap.endedAt()).isNull();
    }

    @Test
    @DisplayName("R28 — el temps net no pot superar el temps de la volta")
    void netTimeCannotExceedLapTime() {
        assertThatThrownBy(() -> Lap.network(1, T0, 600_000L, 10_000, LapValidity.VALID, null, true, 600_001L,
            LapDirection.GATE, null, GateStatus.VERIFIED))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("D15 — la volta de circuit continua exigint inici, temps i sectors")
    void circuitLapKeepsItsInvariants() {
        assertThatThrownBy(() -> new Lap(1, null, 90_000, List.of(90_000L), 4_000, LapValidity.VALID, null, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Lap(1, T0, 90_000, List.of(), 4_000, LapValidity.VALID, null, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(new Lap(1, T0, 90_000, List.of(90_000L), 4_000, LapValidity.VALID, null, null).direction()).isNull();
    }
}
