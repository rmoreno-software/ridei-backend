package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.SyntheticRide;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

class OffRoadStopDetectorTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();

    private static List<StopInterval> detect(List<TelemetrySample> raw) {
        List<TelemetrySample> usable = Telemetry.recorded(raw).samples().stream().filter(ProcessingProfile.OFF_ROAD::accepts).toList();
        return OffRoadStopDetector.detect(usable, List.of(), ProcessingProfile.OFF_ROAD, SETTINGS);
    }

    @Test
    @DisplayName("END-01 — Moià: una sola parada off-road de 8:00 que comença a les 11:00 (±10 s)")
    void moiaHasOneStop() {
        List<StopInterval> stops = detect(MoiaFixture.session());

        assertThat(stops).hasSize(1);
        StopInterval stop = stops.get(0);
        assertThat(stop.fromMillis()).isCloseTo(MoiaFixture.at("11:00:00").toEpochMilli(), within(10_000L));
        assertThat(stop.durationMillis()).isCloseTo(8 * 60_000L, within(10_000L));
    }

    @Test
    @DisplayName("END-05 — només és parada el tros quiet amb mediana < 2 km/h dins de 15 m; la pujada lenta i els 50 s, no")
    void bothConditionsAreNeeded() {
        SyntheticRide ride = new SyntheticRide(5).noise(1);
        ride.ride(60, 20);
        long aFrom = ride.elapsedSeconds();
        // (a) 70 s quiet en un radi de 10 m; Doppler d'1–4 km/h però la majoria per sota de 2
        // (una de cada tres lectures a 3–4 km/h: qualsevol finestra de 10 s en té menys de la meitat)
        AtomicInteger reading = new AtomicInteger();
        ride.noise(10).still(70, r -> reading.getAndIncrement() % 3 == 2 ? 3 + r.nextDouble() : 1 + 0.9 * r.nextDouble()).noise(1);
        long aTo = ride.elapsedSeconds();
        ride.ride(60, 20);
        // (b) 70 s a 2–3 km/h en una pujada tècnica: ~48 m
        ride.ride(70, 2.5, 2, 3);
        ride.ride(60, 20);
        // (c) 50 s quiet
        ride.still(50);
        ride.ride(60, 20);

        List<StopInterval> stops = detect(ride.samples());

        assertThat(stops).hasSize(1);
        long start = SyntheticRide.START.toEpochMilli();
        assertThat(stops.get(0).fromMillis()).isCloseTo(start + aFrom * 1000, within(10_000L));
        assertThat(stops.get(0).toMillis()).isCloseTo(start + aTo * 1000, within(10_000L));
    }

    @Test
    @DisplayName("END-58 — forat de 90 s: reaparèixer a 400 m és moviment; reaparèixer a 5 m és una parada")
    void gapsCountAsStillOnlyWhenClose() {
        SyntheticRide ride = new SyntheticRide(58).noise(2);
        ride.ride(120, 20).gap(90, 400).ride(120, 20);
        long secondGapFrom = ride.elapsedSeconds();
        ride.gap(90, 5).ride(120, 20);

        List<StopInterval> stops = detect(ride.samples());

        assertThat(stops).hasSize(1);
        assertThat(stops.get(0).fromMillis()).isCloseTo(SyntheticRide.START.toEpochMilli() + (secondGapFrom - 1) * 1000, within(10_000L));
        assertThat(stops.get(0).durationMillis()).isCloseTo(91_000L, within(10_000L));
    }
}
