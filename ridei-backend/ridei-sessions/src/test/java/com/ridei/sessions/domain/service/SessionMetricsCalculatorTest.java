package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.MoiaFixture.Altitude;
import com.ridei.sessions.domain.SyntheticRide;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.Stop;
import com.ridei.sessions.domain.model.StopKind;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.service.SessionMetricsCalculator.Result;

class SessionMetricsCalculatorTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();

    private static Result calculate(Telemetry telemetry, ProcessingProfile profile, List<Pause> pauses) {
        return SessionMetricsCalculator.calculate(telemetry, profile, pauses, SETTINGS);
    }

    @Test
    @DisplayName("END-01 — Moià amb baròmetre: durada 1:40:00, en moviment 1:32:00, 1 parada de 8:00 a les 11:00, 32,5 km i 540 m")
    void moiaMetricsWithBarometer() {
        Result result = calculate(Telemetry.recorded(MoiaFixture.session(Altitude.BAROMETER_AND_GPS)), ProcessingProfile.OFF_ROAD, List.of());
        SessionMetrics metrics = result.metrics();

        assertThat(metrics.durationMillis()).isEqualTo(100 * 60_000L);
        assertThat(metrics.movingMillis()).isCloseTo(92 * 60_000L, within(10_000L));
        assertThat(metrics.stopCount()).isEqualTo(1);
        Stop stop = result.stops().get(0);
        assertThat(stop.kind()).isEqualTo(StopKind.OFF_ROAD);
        assertThat(stop.startedAt().toEpochMilli()).isCloseTo(MoiaFixture.at("11:00:00").toEpochMilli(), within(10_000L));
        assertThat(stop.durationMillis()).isCloseTo(8 * 60_000L, within(10_000L));
        assertThat((double) metrics.distanceMeters()).isCloseTo(32_500, within(975.0));
        assertThat(metrics.altitudeSource()).isEqualTo(AltitudeSource.BAROMETER);
        assertThat(metrics.elevationGainMeters().doubleValue()).isCloseTo(540, within(54.0));
    }

    @Test
    @DisplayName("END-01 — Moià amb només altitud GPS: mateixes mètriques i 540 m (±15 %)")
    void moiaMetricsWithGpsOnly() {
        SessionMetrics metrics = calculate(Telemetry.recorded(MoiaFixture.session(Altitude.GPS_ONLY)), ProcessingProfile.OFF_ROAD, List.of())
            .metrics();

        assertThat(metrics.movingMillis()).isCloseTo(92 * 60_000L, within(10_000L));
        assertThat(metrics.altitudeSource()).isEqualTo(AltitudeSource.GPS);
        assertThat(metrics.elevationGainMeters().doubleValue()).isCloseTo(540, within(81.0));
    }

    @Test
    @DisplayName("END-04 — precisió de 20 m i 20,1 m: el perfil off-road conserva la primera i descarta la segona; el circuit, totes dues")
    void accuracyDependsOnProfile() {
        SyntheticRide ride = new SyntheticRide(4).noise(0);
        ride.ride(30, 20).exact(20.0).exact(20.1).ride(30, 20);
        Telemetry telemetry = Telemetry.recorded(ride.samples());

        List<Double> offRoad = calculate(telemetry, ProcessingProfile.OFF_ROAD, List.of()).usableSamples().stream()
            .map(s -> s.accuracyMeters()).filter(a -> a >= 20).toList();
        List<Double> circuit = calculate(telemetry, ProcessingProfile.CIRCUIT, List.of()).usableSamples().stream()
            .map(s -> s.accuracyMeters()).filter(a -> a >= 20).toList();

        assertThat(offRoad).containsExactly(20.0);
        assertThat(circuit).containsExactly(20.0, 20.1);
    }

    @Test
    @DisplayName("END-06 — circuit: boxes de 1:50 a 5 km/h i 30 s a 0 km/h són parades; la frenada de 4 s no; 17:40 en moviment")
    void pitStopsUnchanged() {
        SyntheticRide ride = new SyntheticRide(6).noise(1);
        ride.ride(300, 120).ride(110, 5).ride(300, 120).ride(4, 8).ride(300, 120).still(30);
        ride.ride(1200 - ride.elapsedSeconds() + 1, 120);

        Result result = calculate(Telemetry.recorded(ride.samples()), ProcessingProfile.CIRCUIT, List.of());

        assertThat(result.stops()).extracting(Stop::kind).containsExactly(StopKind.PIT, StopKind.PIT);
        assertThat(result.stops().get(0).durationMillis()).isCloseTo(110_000L, within(2_000L));
        assertThat(result.stops().get(1).durationMillis()).isCloseTo(30_000L, within(2_000L));
        assertThat(result.metrics().movingMillis()).isCloseTo((17 * 60 + 40) * 1000L, within(10_000L));
    }

    @Test
    @DisplayName("END-78 a/c — 1 h rodant, 1 h 30 min de dinar amb una pausa, 1 h més: durada 3:30:00 i 2:00:00 en moviment")
    void lunchStopWithPause() {
        for (long stillBeforePause : new long[] {3600, 1800}) {
            SyntheticRide ride = new SyntheticRide(78).noise(4);
            ride.ride(3600, 30).still(stillBeforePause);
            var pauseFrom = ride.now();
            ride.gap(5400 - stillBeforePause, 0);
            var pauseTo = ride.now();
            ride.ride(3601, 30);

            Result result = calculate(Telemetry.reconstitute(ride.samples()), ProcessingProfile.OFF_ROAD, List.of(new Pause(pauseFrom, pauseTo)));

            assertThat(result.metrics().durationMillis()).isEqualTo(210 * 60_000L);
            assertThat(result.metrics().movingMillis()).isCloseTo(120 * 60_000L, within(10_000L));
            assertThat(result.stops()).hasSize(1);
        }
    }
}
