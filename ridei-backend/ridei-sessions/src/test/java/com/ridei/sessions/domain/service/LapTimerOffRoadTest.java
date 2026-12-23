package com.ridei.sessions.domain.service;

import static com.ridei.sessions.domain.CalafatFixture.GEOMETRY;
import static com.ridei.sessions.domain.CalafatFixture.ride;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

class LapTimerOffRoadTest {

    /** Ritme d'enduro: 36 km/h. Un forat de 20 s a la meta deixa una corda de 200 m que encara talla la línia. */
    private static final DoubleUnaryOperator PROFILE = s -> 10;

    /** 5 voltes; (a) forat de 20 s a mig recorregut de la 1, (b) de 40 s a mig recorregut de la 2, (c) de 20 s a la meta entre la 3 i la 4. */
    private static Telemetry withGaps() {
        List<TelemetrySample> clean = ride(5, PROFILE, 10, 1, false, 99);
        List<Lap> laps = LapTimer.time(Telemetry.recorded(clean), GEOMETRY).timing().laps();
        long l1 = laps.get(0).startedAt().toEpochMilli();
        long l2 = laps.get(1).startedAt().toEpochMilli();
        long l4 = laps.get(3).startedAt().toEpochMilli();
        return Telemetry.recorded(clean.stream()
            .filter(s -> !within(s, l1 + 30_000, l1 + 50_000))
            .filter(s -> !within(s, l2 + 20_000, l2 + 60_000))
            .filter(s -> !within(s, l4 - 10_000, l4 + 10_000))
            .toList());
    }

    private static boolean within(TelemetrySample s, long from, long to) {
        return s.timeMillis() > from && s.timeMillis() < to;
    }

    @Test
    @DisplayName("END-99 — enduro (perfil off-road): forat de 20 s a mig recorregut i a la meta, vàlides; de 40 s, no vàlida per forat")
    void offRoadUsesThirtySecondsAnywhere() {
        LapTiming timing = LapTimer.time(withGaps(), GEOMETRY, ProcessingProfile.OFF_ROAD, List.of()).timing();

        assertThat(timing.laps()).extracting(Lap::validity).startsWith(
            LapValidity.VALID, LapValidity.GPS_GAP, LapValidity.VALID, LapValidity.VALID);
    }

    @Test
    @DisplayName("END-99 — velocitat (perfil circuit): les tres voltes amb forat són no vàlides per forat, com ara")
    void circuitKeepsFiveSeconds() {
        LapTiming timing = LapTimer.time(withGaps(), GEOMETRY, ProcessingProfile.CIRCUIT, List.of()).timing();

        assertThat(timing.laps()).extracting(Lap::validity).startsWith(
            LapValidity.GPS_GAP, LapValidity.GPS_GAP, LapValidity.GPS_GAP, LapValidity.GPS_GAP);
        assertThat(timing).isEqualTo(LapTimer.time(withGaps(), GEOMETRY).timing());
    }

    @Test
    @DisplayName("END-08 — enduro de circuit tancat: la volta per on passa una parada off-road és amb parada; les altres no")
    void offRoadStopsMarkLaps() {
        Telemetry telemetry = Telemetry.recorded(ride(3, PROFILE, 10, 1, false, 8));
        List<Lap> plain = LapTimer.time(telemetry, GEOMETRY).timing().laps();
        long middleOfSecond = plain.get(1).startedAt().toEpochMilli() + plain.get(1).durationMillis() / 2;
        StopInterval stop = new StopInterval(middleOfSecond, middleOfSecond + 1_000, null);

        List<Lap> laps = LapTimer.time(telemetry, GEOMETRY, ProcessingProfile.OFF_ROAD, List.of(stop)).timing().laps();

        assertThat(laps).extracting(Lap::hasStop).containsExactly(false, true, false);
    }
}
