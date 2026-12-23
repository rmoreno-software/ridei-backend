package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.MoiaFixture.Altitude;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.TelemetrySample;

class ElevationGainFilterTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();

    @Test
    @DisplayName("END-01 — Moià amb baròmetre: desnivell positiu de 540 m (±10 %)")
    void moiaWithBarometer() {
        Long gain = ElevationGainFilter.gain(MoiaFixture.session(Altitude.BAROMETER_AND_GPS), AltitudeSource.BAROMETER, SETTINGS);

        assertThat(gain).isNotNull();
        assertThat(gain.doubleValue()).isCloseTo(540, within(54.0));
    }

    @Test
    @DisplayName("END-01 — Moià amb només altitud GPS: desnivell positiu de 540 m (±15 %)")
    void moiaWithGpsOnly() {
        Long gain = ElevationGainFilter.gain(MoiaFixture.session(Altitude.GPS_ONLY), AltitudeSource.GPS, SETTINGS);

        assertThat(gain).isNotNull();
        assertThat(gain.doubleValue()).isCloseTo(540, within(81.0));
    }

    @Test
    @DisplayName("END-07 — 30 min en pla amb altitud GPS amb soroll de ±8 m: desnivell inferior a 15 m")
    void flatGpsNoiseDoesNotAccumulate() {
        List<TelemetrySample> flat = MoiaFixture.generate(
            List.of(new MoiaFixture.Leg(List.of(new Vector(0, 0), new Vector(0, 9000)), 1800, 0)), Altitude.GPS_ONLY, 7);

        Long gain = ElevationGainFilter.gain(flat, AltitudeSource.GPS, SETTINGS);

        assertThat(gain).isLessThan(15);
    }

    @Test
    @DisplayName("R25 — sense altitud no hi ha desnivell")
    void noAltitudeMeansNoGain() {
        assertThat(ElevationGainFilter.gain(MoiaFixture.session(Altitude.NONE), AltitudeSource.NONE, SETTINGS)).isNull();
    }
}
