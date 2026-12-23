package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.service.GateCrossingDetector.Crossing;

class GateCrossingDetectorTest {

    private static final Gate GATE = Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT);
    private static final long T0 = MoiaFixture.START.toEpochMilli();

    private static List<TelemetrySample> track(double speedMps, double... ys) {
        List<TelemetrySample> samples = new ArrayList<>();
        for (int i = 0; i < ys.length; i++) {
            samples.add(new TelemetrySample(T0 + i * 1000L, MoiaFixture.at(0, ys[i]), speedMps, 8.0, null));
        }
        return samples;
    }

    private static List<Crossing> detect(List<TelemetrySample> samples) {
        return GateCrossingDetector.detect(samples, GATE, ProcessingProfile.OFF_ROAD, ProcessingSettings.defaults());
    }

    @Test
    @DisplayName("R27 — el creuament s'interpola entre les dues mostres i el sentit surt de la porta")
    void interpolatesAndKnowsTheDirection() {
        List<Crossing> northbound = detect(track(5, -10, -5, 5, 10));
        List<Crossing> southbound = detect(track(5, 10, 5, -5, -10));

        assertThat(northbound).singleElement().satisfies(c -> {
            assertThat(c.direction()).isEqualTo(LapDirection.GATE);
            assertThat((double) c.timeMillis()).isCloseTo(T0 + 1500, within(1.0));
            assertThat(c.timeless()).isFalse();
        });
        assertThat(southbound).singleElement().satisfies(c -> assertThat(c.direction()).isEqualTo(LapDirection.REVERSE));
    }

    @Test
    @DisplayName("END-02 — els rebots del GPS a tocar de la línia (menys de 50 m de recorregut) no compten")
    void ignoresBounces() {
        assertThat(detect(track(1, -6, -2, 1, -1, 2, -1, 3, 6, 9))).singleElement()
            .satisfies(c -> assertThat(c.direction()).isEqualTo(LapDirection.GATE));
    }

    @Test
    @DisplayName("END-57 — un creuament dins d'un forat de més de 30 s queda sense temps")
    void crossingInsideALongGapIsTimeless() {
        List<TelemetrySample> samples = new ArrayList<>(track(5, -20, -15));
        samples.add(new TelemetrySample(T0 + 47_000, MoiaFixture.at(0, 15), 5.0, 8.0, null));

        assertThat(detect(samples)).singleElement().satisfies(c -> assertThat(c.timeless()).isTrue());
    }
}
