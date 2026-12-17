package com.ridei.sessions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Filtros de subida de las muestras (R2, R4). */
class TelemetryTest {

    private static final long T0 = 1_795_000_000_000L;
    private static final double LAT = 41.0;
    private static final double LON = 2.0;

    @Test
    @DisplayName("VEL-02 — Doppler −1, sin valor y 130 m/s se conservan sin velocidad; 120 m/s se mantiene")
    void invalidDopplerKeepsTheSample() {
        List<TelemetrySample> samples = new ArrayList<>();
        samples.add(fromLogger(T0, -1.0, 5.0));
        samples.add(fromLogger(T0 + 1000, null, 5.0));
        samples.add(fromLogger(T0 + 2000, 130.0, 5.0));
        samples.add(fromLogger(T0 + 3000, 120.0, 5.0));

        assertThat(samples).extracting(TelemetrySample::speedMps).containsExactly(null, null, null, 120.0);
        assertThat(samples).extracting(TelemetrySample::position).doesNotContainNull();
    }

    @Test
    @DisplayName("VEL-24 — 25,0 se queda, 25,1 se descarta, −1 y sin precisión se quedan; repetidas: 40 m/s y luego 90 m/s")
    void accuracyAndRepeatedInstants() {
        List<TelemetrySample> raw = new ArrayList<>();
        raw.add(fromLogger(T0, 50.0, 25.0));
        raw.add(fromLogger(T0 + 1000, 50.0, 25.1));
        raw.add(fromLogger(T0 + 2000, 50.0, -1.0));
        raw.add(fromLogger(T0 + 3000, 50.0, null));
        raw.add(fromLogger(T0 + 4000, 40.0, 5.0));
        raw.add(fromLogger(T0 + 4000, 90.0, 5.0));
        raw.add(fromLogger(T0 + 5000, 40.0, 30.0));
        raw.add(fromLogger(T0 + 5000, 90.0, 5.0));
        for (int i = 6; i < 12; i++) raw.add(fromLogger(T0 + i * 1000L, 50.0, 5.0));

        List<TelemetrySample> kept = Telemetry.recorded(raw).samples();

        assertThat(kept).extracting(TelemetrySample::timeMillis)
            .startsWith(T0, T0 + 2000, T0 + 3000, T0 + 4000, T0 + 5000)
            .doesNotContain(T0 + 1000);
        assertThat(kept.get(1).accuracyMeters()).as("la precisión −1 se guarda como desconocida").isNull();
        assertThat(kept.get(2).accuracyMeters()).isNull();
        assertThat(kept.get(3).speedMps()).isEqualTo(40.0);
        assertThat(kept.get(4).speedMps()).isEqualTo(90.0);
    }

    @Test
    @DisplayName("Una precisión no finita también se guarda como desconocida")
    void nonFiniteAccuracyIsUnknown() {
        assertThat(fromLogger(T0, 50.0, Double.NaN).accuracyMeters()).isNull();
        assertThat(fromLogger(T0, 50.0, Double.POSITIVE_INFINITY).accuracyMeters()).isNull();
    }

    private static TelemetrySample fromLogger(long time, Double speedMps, Double accuracy) {
        return TelemetrySample.fromLogger(time, LAT + (time - T0) * 1e-7, LON, speedMps, accuracy, null).orElseThrow();
    }
}
