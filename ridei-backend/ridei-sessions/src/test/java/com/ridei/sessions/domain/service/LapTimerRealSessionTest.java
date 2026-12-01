package com.ridei.sessions.domain.service;

import static com.ridei.sessions.domain.CalafatFixture.GEOMETRY;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Una tanda real en Calafat (2026-11-27, móvil a 1 Hz). Con la meta de V8 (16,5 m) se perdían
 * tres pasos seguidos por meta, porque se rueda entre 11,5 y 27,6 m de su extremo izquierdo, y
 * salía una "vuelta" de 403 s y 12,2 km. Con la de V10 (36 m) cuentan todos.
 */
class LapTimerRealSessionTest {

    @Test
    void timesEveryLapOfARealCalafatSessionAndIgnoresThePitLane() throws IOException {
        LapTiming timing = LapTimer.time(Telemetry.recorded(load("/telemetry/calafat-2026-11-27.csv")), GEOMETRY).timing();

        assertThat(timing.reversedDirection()).isFalse();
        // 7 pasos por meta en pista → 6 vueltas; las dos entradas a boxes (a 47,7 m) no cuentan.
        assertThat(timing.laps()).hasSize(6).allMatch(Lap::isValid);
        assertThat(timing.laps()).allSatisfy(lap -> assertThat(lap.durationMillis()).isBetween(98_000L, 104_000L));
        // La única vuelta que la meta de V8 cronometraba bien no cambia.
        assertThat(timing.laps().get(4).durationMillis()).isEqualTo(101_985L);
    }

    private static List<TelemetrySample> load(String resource) throws IOException {
        List<TelemetrySample> samples = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(LapTimerRealSessionTest.class.getResourceAsStream(resource), StandardCharsets.US_ASCII))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split(",", -1);
                TelemetrySample.fromLogger(
                    Long.parseLong(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]),
                    f[3].isEmpty() ? null : Double.parseDouble(f[3]),
                    f[4].isEmpty() ? null : Double.parseDouble(f[4]),
                    null
                ).ifPresent(samples::add);
            }
        }
        return samples;
    }
}
