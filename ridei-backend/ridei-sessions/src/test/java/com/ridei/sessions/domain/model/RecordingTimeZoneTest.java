package com.ridei.sessions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Zona horaria de grabación: un id exacto de la tzdb o nada (R16, C11). */
class RecordingTimeZoneTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Europe/Madrid", "US/Eastern", "UTC", "Etc/UTC", "Etc/GMT+2"})
    @DisplayName("VEL-55 — las zonas de la tzdb se aceptan sin cambios")
    void acceptsTzdbIds(String id) {
        assertThat(RecordingTimeZone.parse(id)).hasValue(new RecordingTimeZone(id));
    }

    @ParameterizedTest(name = "[{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"Mart/Olimp", "   ", "GMT+2", "UTC+2", "+02:00", "europe/madrid"})
    @DisplayName("VEL-55 — una zona no válida o vacía no se guarda")
    void rejectsInvalidZones(String raw) {
        assertThat(RecordingTimeZone.parse(raw)).isEmpty();
    }

    @Test
    @DisplayName("VEL-55 — una zona de 65 caracteres no se guarda")
    void rejectsTooLongZones() {
        String tooLong = "Europe/" + "x".repeat(58);

        assertThat(tooLong).hasSize(65);
        assertThat(RecordingTimeZone.parse(tooLong)).isEmpty();
    }
}
