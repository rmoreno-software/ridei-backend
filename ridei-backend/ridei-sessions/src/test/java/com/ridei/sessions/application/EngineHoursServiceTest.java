package com.ridei.sessions.application;

import static com.ridei.sessions.application.RecordSessionEnduroTest.KTM;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MOIA;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NOW;
import static com.ridei.sessions.application.RecordSessionEnduroTest.ROGER;
import static com.ridei.sessions.application.RecordSessionEnduroTest.atMoia;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.application.port.in.GetEngineHoursUseCase.MotorbikeHours;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.EngineHoursContribution;
import com.ridei.sessions.domain.model.EngineHoursOrigin;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.port.out.GaragePort;

class EngineHoursServiceTest {

    static final MotorbikeId SOLD = MotorbikeId.of("40000000-0000-4000-8000-0000000000aa");

    ProcessingTestKit kit;
    RecordSessionService record;
    EngineHoursService hours;

    @BeforeEach
    void setUp() {
        kit = new ProcessingTestKit(new InMemorySessions(), new InMemoryTelemetry(), ProcessingTestKit.FakeSiteCatalog.of(MOIA),
            Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        hours = new EngineHoursService(kit.engineHours);
    }

    private void contribution(MotorbikeId motorbike, String name, Duration ago, long millis, EngineHoursOrigin origin) {
        SessionId id = SessionId.newId();
        kit.engineHours.save(new EngineHoursContribution(id, ROGER, motorbike, name, NOW.minus(ago), millis, origin));
    }

    @Test
    @DisplayName("END-03 — la sessió de Moià aporta el seu temps en moviment a la moto (5 520 000 ms ± 10 s)")
    void moiaSessionContributesItsMovingTime() {
        record.record(atMoia(SessionId.newId(), MoiaFixture.session()));

        assertThat(hours.engineHours(ROGER, null)).singleElement().satisfies(m -> {
            assertThat(m.motorbikeId()).isEqualTo(KTM.motorbikeId());
            assertThat(m.totalMillis()).isCloseTo(5_520_000L, within(10_000L));
            assertThat(m.estimatedMillis()).isZero();
            assertThat(m.sessionCount()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("END-43, R51 i R81 — suma exacta per moto amb la part estimada; una moto que ja no és al garatge surt amb el nom de la sessió més recent")
    void sumsByMotorbike() {
        contribution(SOLD, "Beta vella", Duration.ofDays(400), 30_000_000, EngineHoursOrigin.MEASURED);
        contribution(SOLD, "Beta 300", Duration.ofDays(300), 6_000_000, EngineHoursOrigin.MEASURED);
        contribution(SOLD, "Beta 300", Duration.ofDays(350), 1_500, EngineHoursOrigin.ESTIMATED);
        contribution(KTM.motorbikeId(), "KTM 300 EXC", Duration.ofDays(1), 3_600_000, EngineHoursOrigin.MEASURED);
        kit.engineHours.save(new EngineHoursContribution(SessionId.newId(), RiderId.of("50000000-0000-4000-8000-0000000000ff"), SOLD,
            "Una altra", NOW, 999, EngineHoursOrigin.MEASURED));

        List<MotorbikeHours> all = hours.engineHours(ROGER, null);

        assertThat(all).extracting(MotorbikeHours::motorbikeId).containsExactly(KTM.motorbikeId(), SOLD);
        assertThat(all.get(1)).isEqualTo(new MotorbikeHours(SOLD, "Beta 300", 36_001_500, 1_500, 3));
        assertThat(hours.engineHours(ROGER, SOLD)).singleElement().extracting(MotorbikeHours::sessionCount).isEqualTo(3);
        assertThat(hours.engineHours(ROGER, MotorbikeId.of("40000000-0000-4000-8000-0000000000bb"))).isEmpty();
    }

    // ── Cobertura de la verificació (2026-12-22) ────────────────────────────────────────

    @Test
    @DisplayName("END-24 a i R50 — es canvia un valor ⚙ de la parada off-road i es reprocessa dues vegades: l'aportació es reemplaça pel nou temps en moviment, sense duplicar")
    void reprocessingReplacesTheContribution() {
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        long before = hours.engineHours(ROGER, null).get(0).totalMillis();

        // Parada mínima de 10 min: la de 8:00 a la furgoneta deixa de ser parada i passa a ser moviment.
        com.ridei.sessions.domain.model.ProcessingSettings d = ProcessingTestKit.SETTINGS;
        com.ridei.sessions.domain.model.ProcessingSettings changed = new com.ridei.sessions.domain.model.ProcessingSettings(
            600_000, d.stopMedianKmh(), d.stopRadiusMeters(), d.medianWindowMillis(), d.gapStillRadiusMeters(),
            d.barometerWindowMillis(), d.barometerHysteresisMeters(), d.gpsAltitudeWindowMillis(), d.gpsAltitudeHysteresisMeters(),
            d.crossingDebounceMeters(), d.paddockTripMaxFromGateMeters(), d.paddockTripLapRatio(), d.defaultShortestLapMeters(),
            d.paddockVisitMinMillis(), d.paddockVisitInsetMeters(), d.paddockVisitToleratedSamples(), d.gateProposalLineMeters(),
            d.gateDiscardRadiusMeters(), d.gateDiscardDays(), d.gateDiscardRiders(), d.venueMinShare(), d.venuePinRadiusMeters(),
            d.outsideVenueShare(), d.nearbyMaxRadiusKm(), d.continuationMillis(), d.retryMaxMillis(), d.gateFlipShare(),
            d.gateFlipMinRiders(), d.gateFlipMinCrossings(), d.gateFlipWindowDays());
        TrackReprocessor reprocessor = new TrackReprocessor(kit.sessions, kit.telemetry, kit.queue, kit.engineHours, kit.gates, kit.gates,
            changed, kit.clock);

        reprocessor.reprocess(kit.sessions.findById(id).orElseThrow(), kit.catalog);
        reprocessor.reprocess(kit.sessions.findById(id).orElseThrow(), kit.catalog);

        long moving = kit.sessions.findById(id).orElseThrow().processing().metrics().movingMillis();
        assertThat(moving).isNotEqualTo(before);
        assertThat(hours.engineHours(ROGER, null)).singleElement().satisfies(m -> {
            assertThat(m.totalMillis()).isEqualTo(moving);
            assertThat(m.sessionCount()).isEqualTo(1);
        });
    }

    private RecordSessionService recorderWith(com.ridei.sessions.domain.model.MotorbikeSnapshot bike, ProcessingTestKit on) {
        return on.recordService(id -> id.equals(bike.motorbikeId()) ? Optional.of(bike) : Optional.empty());
    }

    private static RecordSessionCommand anywhere(SessionId id, com.ridei.sessions.domain.model.MotorbikeSnapshot bike,
                                                 List<com.ridei.sessions.domain.model.TelemetrySample> samples) {
        return new RecordSessionCommand(id, ROGER, null, null, null, null, bike.motorbikeId(), null, null, null, null, null, null,
            List.of(), samples);
    }

    @Test
    @DisplayName("END-06 — circuit de 20:00 amb dues parades de boxes: la moto suma 17:40 (±10 s) d'hores de motor")
    void pitStopsHours() {
        ProcessingTestKit empty = new ProcessingTestKit(new InMemorySessions(), new InMemoryTelemetry(), ProcessingTestKit.FakeSiteCatalog.of(),
            Clock.fixed(NOW, ZoneOffset.UTC));
        com.ridei.sessions.domain.model.MotorbikeSnapshot r6 = new com.ridei.sessions.domain.model.MotorbikeSnapshot(
            MotorbikeId.of("40000000-0000-4000-8000-0000000000d6"), "R6", "SUPERSPORT", "ASPHALT");
        com.ridei.sessions.domain.SyntheticRide ride = new com.ridei.sessions.domain.SyntheticRide(6).noise(1);
        ride.ride(300, 120).ride(110, 5).ride(300, 120).ride(4, 8).ride(300, 120).still(30);
        ride.ride(1200 - ride.elapsedSeconds() + 1, 120);

        recorderWith(r6, empty).record(anywhere(SessionId.newId(), r6, ride.samples()));

        assertThat(new EngineHoursService(empty.engineHours).engineHours(ROGER, r6.motorbikeId())).singleElement()
            .satisfies(m -> assertThat(m.totalMillis()).isCloseTo((17 * 60 + 40) * 1000L, within(10_000L)));
    }

    @Test
    @DisplayName("END-08 — una parada off-road de 3:00 no compta com a temps en moviment ni com a hores de motor")
    void offRoadStopIsNotEngineTime() {
        ProcessingTestKit empty = new ProcessingTestKit(new InMemorySessions(), new InMemoryTelemetry(), ProcessingTestKit.FakeSiteCatalog.of(),
            Clock.fixed(NOW, ZoneOffset.UTC));
        com.ridei.sessions.domain.SyntheticRide ride = new com.ridei.sessions.domain.SyntheticRide(8).noise(3);
        ride.ride(900, 25).still(180).ride(901, 25);

        recorderWith(KTM, empty).record(anywhere(SessionId.newId(), KTM, ride.samples()));

        assertThat(new EngineHoursService(empty.engineHours).engineHours(ROGER, KTM.motorbikeId())).singleElement()
            .satisfies(m -> assertThat(m.totalMillis()).isCloseTo(30 * 60_000L, within(10_000L)));
    }

    @Test
    @DisplayName("END-20 — una sessió fora del recinte (més del 30 % fora del perímetre) es marca, i les seves hores compten senceres")
    void outsideVenueHoursCountInFull() {
        com.ridei.sessions.domain.model.Polygon half = com.ridei.sessions.domain.model.Polygon.of(List.of(
            MoiaFixture.at(-600, -2300), MoiaFixture.at(300, -2300), MoiaFixture.at(300, 3000), MoiaFixture.at(-600, 3000)));
        com.ridei.sessions.domain.model.SiteVenue partial = new com.ridei.sessions.domain.model.SiteVenue(MOIA.ref(), MOIA.pin(), half,
            MOIA.paddock(), MOIA.tracks());
        ProcessingTestKit outside = new ProcessingTestKit(new InMemorySessions(), new InMemoryTelemetry(),
            ProcessingTestKit.FakeSiteCatalog.of(partial), Clock.fixed(NOW, ZoneOffset.UTC));
        SessionId id = SessionId.newId();

        com.ridei.sessions.domain.model.Session session = recorderWith(KTM, outside).record(RecordSessionEnduroTest.upload(id, ROGER,
            MOIA.id(), RecordSessionEnduroTest.CORRIOLS.id(), null, com.ridei.sessions.domain.model.FixedLevel.TRACK, null,
            MoiaFixture.session())).session();

        assertThat(session.processing().outsideVenue()).isTrue();
        assertThat(new EngineHoursService(outside.engineHours).engineHours(ROGER, KTM.motorbikeId())).singleElement()
            .satisfies(m -> assertThat(m.totalMillis()).isEqualTo(session.processing().metrics().movingMillis()));
    }
}
