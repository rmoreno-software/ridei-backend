package com.ridei.sessions.infrastructure.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.TelemetrySample;

/** Pla §0.2: {@code ridei-bin-v2} amb altitud; {@code ridei-bin-v1} continua llegible. */
class TelemetryCodecTest {

    @Test
    @DisplayName("END-23 — v2 d'anada i tornada amb altitud GPS, precisió vertical i baròmetre (i sense)")
    void v2RoundTrip() {
        List<TelemetrySample> samples = List.of(
            new TelemetrySample(1_000L, GeoPoint.of(41.81, 2.10), 5.5, 4.0, 12.0, 512.5, 3.0, 498.25),
            new TelemetrySample(2_000L, GeoPoint.of(41.8101, 2.1001), null, null, null, null, null, null),
            new TelemetrySample(3_000L, GeoPoint.of(41.8102, 2.1002), 6.0, 5.0, null, 515.0, null, null));

        byte[] data = TelemetryCodec.encode(samples);
        List<TelemetrySample> decoded = TelemetryCodec.decode(TelemetryCodec.ENCODING, data);

        assertThat(TelemetryCodec.ENCODING).isEqualTo("ridei-bin-v2");
        assertThat(decoded).hasSize(3);
        assertThat(decoded.get(0).altitudeMeters()).isEqualTo(512.5);
        assertThat(decoded.get(0).altitudeAccuracyMeters()).isEqualTo(3.0);
        assertThat(decoded.get(0).barometricAltitudeMeters()).isEqualTo(498.25);
        assertThat(decoded.get(0).speedMps()).isEqualTo(5.5);
        assertThat(decoded.get(1).altitudeMeters()).isNull();
        assertThat(decoded.get(1).barometricAltitudeMeters()).isNull();
        assertThat(decoded.get(2).altitudeMeters()).isEqualTo(515.0);
        assertThat(decoded.get(2).altitudeAccuracyMeters()).isNull();
        assertThat(decoded.get(2).position()).isEqualTo(GeoPoint.of(41.8102, 2.1002));
    }

    @Test
    @DisplayName("END-23 — una sessió antiga (ridei-bin-v1) es llegeix igual, sense altitud")
    void v1IsStillReadable() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeInt(1);
            out.writeLong(1_000L);
            out.writeDouble(41.81);
            out.writeDouble(2.10);
            out.writeFloat(5.5f);
            out.writeFloat(Float.NaN);
            out.writeFloat(12f);
        }

        List<TelemetrySample> decoded = TelemetryCodec.decode("ridei-bin-v1", bytes.toByteArray());

        assertThat(decoded).singleElement().satisfies(sample -> {
            assertThat(sample.timeMillis()).isEqualTo(1_000L);
            assertThat(sample.speedMps()).isEqualTo(5.5);
            assertThat(sample.accuracyMeters()).isNull();
            assertThat(sample.leanDegrees()).isEqualTo(12.0);
            assertThat(sample.altitudeMeters()).isNull();
            assertThat(sample.barometricAltitudeMeters()).isNull();
        });
    }
}
