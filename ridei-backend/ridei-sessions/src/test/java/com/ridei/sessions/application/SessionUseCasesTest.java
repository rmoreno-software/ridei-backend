package com.ridei.sessions.application;

import static com.ridei.sessions.domain.CalafatFixture.LAYOUT;
import static com.ridei.sessions.domain.CalafatFixture.R6;
import static com.ridei.sessions.domain.CalafatFixture.ride;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.DoubleUnaryOperator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.SpeedFixture;
import com.ridei.sessions.domain.SpeedFixture.Ride;
import com.ridei.sessions.domain.exception.LapNotFoundException;
import com.ridei.sessions.domain.exception.LayoutNotFoundException;
import com.ridei.sessions.domain.exception.MotorbikeNotFoundException;
import com.ridei.sessions.domain.exception.SessionHasNoSamplesException;
import com.ridei.sessions.domain.exception.SessionIdConflictException;
import com.ridei.sessions.domain.exception.SessionNotFoundException;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RecordingTimeZone;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TrackCondition;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.GaragePort;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.infrastructure.adapter.in.rest.RecordSessionRequestDTO;
import com.ridei.sessions.infrastructure.adapter.in.rest.RecordSessionRequestDTO.SampleDTO;

class SessionUseCasesTest {

    static final RiderId ROGER = RiderId.of("11111111-1111-4111-8111-111111111111");
    static final RiderId OTHER = RiderId.of("22222222-2222-4222-8222-222222222222");
    static final DoubleUnaryOperator PROFILE = s -> 26 + 14 * Math.cos(2 * Math.PI * s / 400);
    static final DoubleUnaryOperator FASTER = s -> PROFILE.applyAsDouble(s) * 1.05;

    static final Instant NOW = Instant.parse("2026-11-28T18:00:00Z");
    static final Instant LONG_AGO = Instant.parse("2026-01-01T00:00:00Z");

    InMemorySessions sessions;
    InMemoryTelemetry telemetry;
    RecordSessionService record;
    ListSessionsService list;
    ManageSessionService manage;
    LapAnalysisService analysis;
    PersonalRecordsService records;
    BackfillLapSpeedsService backfill;
    /** El catálogo de circuitos: se puede cambiar o borrar un trazado, o hacer que falle si se le llama. */
    Map<LayoutId, LayoutSnapshot> catalogLayouts;
    ProcessingTestKit.FakeSiteCatalog catalog;
    ProcessingTestKit kit;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessions();
        telemetry = new InMemoryTelemetry();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        catalogLayouts = new HashMap<>(Map.of(LAYOUT.layoutId(), LAYOUT, SpeedFixture.LAYOUT_ID, SpeedFixture.LAYOUT));
        catalog = ProcessingTestKit.FakeSiteCatalog.fromLayouts(() -> catalogLayouts.values());
        kit = new ProcessingTestKit(sessions, telemetry, catalog, clock);
        // el garaje solo conoce la R6 (en producción responde con las motos del token)
        GaragePort garage = id -> id.equals(R6.motorbikeId()) ? Optional.of(R6) : Optional.empty();
        record = kit.recordService(garage);
        list = new ListSessionsService(sessions, telemetry);
        manage = kit.manageService();
        analysis = new LapAnalysisService(sessions, telemetry);
        records = new PersonalRecordsService(sessions, new ManualLapTimeUseCasesTest.InMemoryManualLapTimes());
        backfill = new BackfillLapSpeedsService(sessions, telemetry);
    }

    @Test
    void recordsAndTimesAnUploadedSession() {
        RecordSessionResult result = record.record(command(SessionId.newId(), ROGER, PROFILE));

        assertThat(result.created()).isTrue();
        Session session = result.session();
        assertThat(session.timing().validLaps()).hasSize(3);
        assertThat(session.name()).isEqualTo("Tanda tarde");
        assertThat(session.conditions().trackCondition()).isEqualTo(TrackCondition.DRY);
        assertThat(telemetry.store).containsKey(session.id());
    }

    @Test
    void retryingAnUploadReturnsTheSameSessionWithoutDuplicating() {
        SessionId id = SessionId.newId();
        record.record(command(id, ROGER, PROFILE));

        RecordSessionResult retry = record.record(command(id, ROGER, PROFILE));

        assertThat(retry.created()).isFalse();
        assertThat(sessions.store).hasSize(1);
    }

    @Test
    void anotherRiderCannotReuseASessionId() {
        SessionId id = SessionId.newId();
        record.record(command(id, ROGER, PROFILE));

        assertThatThrownBy(() -> record.record(command(id, OTHER, PROFILE))).isInstanceOf(SessionIdConflictException.class);
    }

    @Test
    void rejectsAMotorbikeThatIsNotInTheRidersGarage() {
        RecordSessionCommand base = command(SessionId.newId(), ROGER, PROFILE);
        RecordSessionCommand foreignBike = new RecordSessionCommand(base.sessionId(), ROGER, base.venueId(), base.layoutId(),
            MotorbikeId.of("99999999-9999-4999-8999-999999999999"), null, null, null, null, base.samples());

        assertThatThrownBy(() -> record.record(foreignBike)).isInstanceOf(MotorbikeNotFoundException.class);
        assertThat(sessions.store).isEmpty();
    }

    @Test
    @DisplayName("C§1.7 pas 0 — un traçat que ja no existeix ja no es rebutja: la sessió s'accepta, el traçat es descarta i queda pendent de triar-lo")
    void unknownLayoutIsDiscardedNotRejected() {
        RecordSessionCommand base = command(SessionId.newId(), ROGER, PROFILE);
        RecordSessionCommand unknownLayout = new RecordSessionCommand(base.sessionId(), ROGER, base.venueId(),
            LayoutId.of("99999999-9999-4999-8999-999999999999"), base.motorbikeId(), null, null, null, null, base.samples());

        RecordSessionResult result = record.record(unknownLayout);

        assertThat(result.created()).isTrue();
        assertThat(result.session().association().layout()).isNull();
        assertThat(result.session().association().status()).isEqualTo(com.ridei.sessions.domain.model.AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(result.session().timing().laps()).isEmpty();
        assertThat(kit.engineHours.store).containsKey(result.session().id());
    }

    @Test
    void onlyTheFastestSessionHoldsThePersonalBest() {
        Session slow = record.record(command(SessionId.newId(), ROGER, PROFILE)).session();
        Session fast = record.record(command(SessionId.newId(), ROGER, FASTER)).session();

        List<SessionSummary> mine = list.list(new ListSessionsQuery(ROGER, null, null, null));

        assertThat(mine).hasSize(2);
        assertThat(mine).filteredOn(SessionSummary::personalBest).extracting(s -> s.session().id()).containsExactly(fast.id());
        assertThat(list.get(ROGER, slow.id()).personalBest()).isFalse();
        assertThat(analysis.reference(ROGER, LAYOUT.layoutId(), R6.motorbikeId()).orElseThrow().session().id()).isEqualTo(fast.id());
    }

    @Test
    void sessionsOfAnotherRiderAreInvisible() {
        Session mine = record.record(command(SessionId.newId(), ROGER, PROFILE)).session();

        assertThat(list.list(new ListSessionsQuery(OTHER, null, null, null))).isEmpty();
        assertThatThrownBy(() -> list.get(OTHER, mine.id())).isInstanceOf(SessionNotFoundException.class);
        assertThatThrownBy(() -> analysis.trace(OTHER, mine.id(), 1)).isInstanceOf(SessionNotFoundException.class);
        assertThatThrownBy(() -> manage.delete(OTHER, mine.id())).isInstanceOf(SessionNotFoundException.class);
        assertThat(sessions.store).containsKey(mine.id());
    }

    @Test
    void editsAndRecalculatesOwnSessions() {
        Session session = record.record(command(SessionId.newId(), ROGER, PROFILE)).session();

        Session edited = manage.edit(new EditSessionCommand(ROGER, session.id(), "Tanda 3", null, "Frenar más tarde en T4"));
        Session recalculated = manage.recalculate(ROGER, session.id());

        assertThat(edited.name()).isEqualTo("Tanda 3");
        assertThat(edited.notes()).isEqualTo("Frenar más tarde en T4");
        assertThat(recalculated.timing().laps()).isEqualTo(session.timing().laps());
    }

    @Test
    @DisplayName("VEL-13 — el omplert no toca tiempos, validez ni updatedAt, y el rango sale a ±0,1 del de subida")
    void backfillsSpeedsOfOldSessionsWithoutChangingTimes() {
        Session recorded = record.record(command(SessionId.newId(), ROGER, PROFILE)).session();
        // Como quedó guardada antes de la V3: mismas vueltas, sin velocidad.
        LapTiming withoutSpeed = new LapTiming(
            recorded.timing().laps().stream()
                .map(l -> new Lap(l.number(), l.startedAt(), l.durationMillis(), l.sectorMillis(), l.distanceMeters(), l.validity(), null, null))
                .toList(),
            recorded.timing().sectorCount(), recorded.timing().reversedDirection());
        Session old = Session.reconstitute(recorded.id(), ROGER, recorded.layout(), recorded.motorbike(), recorded.name(),
            recorded.conditions(), recorded.notes(), null, recorded.startedAt(), recorded.endedAt(), withoutSpeed,
            recorded.createdAt(), Instant.parse("2026-01-01T00:00:00Z"));
        sessions.save(old);
        BackfillLapSpeedsService backfill = new BackfillLapSpeedsService(sessions, telemetry);

        assertThat(backfill.pending()).containsExactly(old.id());
        assertThat(backfill.backfill(old.id())).isTrue();

        Session filled = sessions.findById(old.id()).orElseThrow();
        assertThat(filled.timing().laps()).isEqualTo(withoutSpeed.laps().stream()
            .map(l -> new Lap(l.number(), l.startedAt(), l.durationMillis(), l.sectorMillis(), l.distanceMeters(), l.validity(),
                filled.timing().lap(l.number()).orElseThrow().speed(), filled.timing().lap(l.number()).orElseThrow().hasStop()))
            .toList());
        assertThat(filled.timing().laps()).allMatch(l -> l.speed() != null && l.hasStop() != null);
        for (Lap lap : filled.timing().laps()) {
            SpeedRange atUpload = recorded.timing().lap(lap.number()).orElseThrow().speed();
            assertThat(lap.speed().minKmh()).isCloseTo(atUpload.minKmh(), within(0.1 + 1e-9));
            assertThat(lap.speed().maxKmh()).isCloseTo(atUpload.maxKmh(), within(0.1 + 1e-9));
        }
        assertThat(filled.updatedAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(backfill.pending()).isEmpty();
        assertThat(backfill.backfill(old.id())).isFalse();
    }

    @Test
    void comparesALapWithTheIdealLap() {
        Session session = record.record(command(SessionId.newId(), ROGER, PROFILE)).session();

        var comparison = analysis.compare(ROGER, session.id(), 1, new LapReference.Ideal());

        assertThat(comparison.reference().lapNumber()).isZero();
        assertThat(comparison.finalDeltaMillis()).isGreaterThanOrEqualTo(0);
    }

    // ── Velocidad máxima ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("VEL-22 — otro piloto: detalle, traza y recálculo dan no encontrada y la sesión no cambia; récords y lista solo propios")
    void anotherRidersSpeedDataIsInvisible() {
        Session mine = record.record(speedCommand(threeLaps().samples(), null)).session();
        LapTiming before = mine.timing();

        assertThatThrownBy(() -> list.get(OTHER, mine.id())).isInstanceOf(SessionNotFoundException.class);
        assertThatThrownBy(() -> analysis.trace(OTHER, mine.id(), 1)).isInstanceOf(SessionNotFoundException.class);
        assertThatThrownBy(() -> manage.recalculate(OTHER, mine.id())).isInstanceOf(SessionNotFoundException.class);
        Session stored = sessions.findById(mine.id()).orElseThrow();
        assertThat(stored.timing()).isEqualTo(before);
        assertThat(stored.updatedAt()).isEqualTo(mine.updatedAt());
        assertThat(records.records(OTHER, null, null)).isEmpty();
        assertThat(list.list(new ListSessionsQuery(OTHER, null, null, null))).isEmpty();
        assertThat(records.records(ROGER, null, null)).hasSize(1);
    }

    @Test
    @DisplayName("VEL-26 — una sesión antigua sin muestras sigue pendiente; la otra se rellena")
    void oldSessionWithoutSamplesStaysPending() {
        Session withSamples = stripSpeeds(record.record(speedCommand(threeLaps().samples(), null)).session());
        Session withoutSamples = stripSpeeds(record.record(speedCommand(threeLaps().samples(), null)).session());
        telemetry.store.remove(withoutSamples.id());

        assertThat(backfill.pending()).containsExactlyInAnyOrder(withSamples.id(), withoutSamples.id());
        assertThat(backfill.backfill(withoutSamples.id())).isFalse();
        assertThat(backfill.backfill(withSamples.id())).isTrue();

        assertThat(backfill.pending()).containsExactly(withoutSamples.id());
        assertThat(sessions.findById(withoutSamples.id()).orElseThrow().timing().laps()).allMatch(l -> l.speed() == null);
        assertThat(sessions.findById(withSamples.id()).orElseThrow().timing().laps()).allMatch(l -> l.speed() != null);
    }

    @Test
    @DisplayName("VEL-27 — recalcular con el trazado nuevo: vuelta 2 TOO_SHORT, sesión y récord (80–250), updatedAt nuevo y traza con el trazado nuevo")
    void recalculatesWithTheCurrentLayout() {
        Ride ride = SpeedFixture.ride(1).laps(2).lap(1, 80, 250).lap(2, 66, 272);
        // la vuelta 2 recorre un 10 % menos (Doppler × 0,9): válida en el óvalo, demasiado corta en el nuevo
        ride.specs().stream()
            .filter(s -> s.distance() >= SpeedFixture.RING_METERS && s.distance() < 2 * SpeedFixture.RING_METERS)
            .forEach(s -> s.kmh(s.kmh() * 0.9));
        Session session = asOldVersion(record.record(speedCommand(ride.samples(), null)).session(), false);
        assertThat(session.timing().laps()).extracting(Lap::validity).containsExactly(LapValidity.VALID, LapValidity.VALID);
        catalogLayouts.put(SpeedFixture.LAYOUT_ID, SpeedFixture.layout(SpeedFixture.LONGER_GEOMETRY));

        Session recalculated = manage.recalculate(ROGER, session.id());

        assertThat(recalculated.timing().lap(1).orElseThrow().speed()).isEqualTo(new SpeedRange(80.0, 250.0));
        assertThat(recalculated.timing().lap(2).orElseThrow().validity()).isEqualTo(LapValidity.TOO_SHORT);
        assertThat(recalculated.timing().speedRange()).hasValue(new SpeedRange(80.0, 250.0));
        assertThat(records.records(ROGER, null, null).get(0).speed()).hasValue(new SpeedRange(80.0, 250.0));
        assertThat(recalculated.updatedAt()).isEqualTo(NOW);
        assertThat(analysis.trace(ROGER, session.id(), 1).lengthMeters()).isEqualTo(SpeedFixture.LONGER_GEOMETRY.lengthMeters());
    }

    @Test
    @DisplayName("VEL-28 — recalcular con el trazado borrado: trazado no encontrado y la sesión no cambia")
    void recalculateWithADeletedLayout() {
        Session session = record.record(speedCommand(threeLaps().samples(), null)).session();
        catalogLayouts.remove(SpeedFixture.LAYOUT_ID);

        assertThatThrownBy(() -> manage.recalculate(ROGER, session.id())).isInstanceOf(LayoutNotFoundException.class);
        assertThat(sessions.findById(session.id()).orElseThrow().timing()).isEqualTo(session.timing());
    }

    @Test
    @DisplayName("VEL-35 — un salto de GPS no es la máxima de la vuelta, la sesión ni el récord (250,0), tampoco al recalcular")
    void gpsJumpIsNotTheMaximum() {
        Ride ride = SpeedFixture.ride(1).laps(1).lap(1, 150, 250);
        ride.jump(ride.indexAt(1, SpeedFixture.BACK_STRAIGHT - 300), 360);

        Session session = record.record(speedCommand(ride.samples(), null)).session();

        assertThat(session.timing().lap(1).orElseThrow().speed().maxKmh()).isEqualTo(250.0);
        assertThat(session.timing().speedRange().orElseThrow().maxKmh()).isEqualTo(250.0);
        assertThat(records.records(ROGER, null, null).get(0).speed().orElseThrow().maxKmh()).isEqualTo(250.0);
        Session recalculated = manage.recalculate(ROGER, session.id());
        assertThat(recalculated.timing()).isEqualTo(session.timing());
    }

    @Test
    @DisplayName("VEL-39 — una sesión con rango de antes de la v0.3 no se rellena ni cambia; al recalcular pasa a (78,0–250,0)")
    void sessionsWithARangeAreKeptUntilRecalculated() {
        Ride ride = SpeedFixture.ride(1).laps(3).lap(1, 80, 250).lap(2, 78, 248).lap(3, 60, 249).stop(3, 600, 41, 2.0);
        Session old = asOldVersion(record.record(speedCommand(ride.samples(), null)).session(), true);
        assertThat(old.timing().speedRange()).hasValue(new SpeedRange(2.0, 250.0));

        assertThat(backfill.pending()).isEmpty();
        assertThat(backfill.backfill(old.id())).isFalse();
        Session kept = sessions.findById(old.id()).orElseThrow();
        assertThat(kept.timing()).isEqualTo(old.timing());
        assertThat(kept.updatedAt()).isEqualTo(LONG_AGO);

        Session recalculated = manage.recalculate(ROGER, old.id());
        Lap third = recalculated.timing().lap(3).orElseThrow();
        assertThat(third.validity()).isEqualTo(LapValidity.VALID);
        assertThat(third.speed()).isEqualTo(new SpeedRange(2.0, 249.0));
        assertThat(third.hasStop()).isTrue();
        assertThat(recalculated.timing().speedRange()).hasValue(new SpeedRange(78.0, 250.0));
    }

    @Test
    @DisplayName("VEL-47 — la zona horaria de grabación se guarda y se devuelve tal como llegó")
    void storesTheRecordingTimeZone() {
        Session session = record.record(speedCommand(threeLaps().samples(), new RecordingTimeZone("Europe/Madrid"))).session();

        assertThat(sessions.findById(session.id()).orElseThrow().timeZone()).hasValue(new RecordingTimeZone("Europe/Madrid"));
        assertThat(list.get(ROGER, session.id()).session().timeZone()).hasValue(new RecordingTimeZone("Europe/Madrid"));
        assertThat(list.list(new ListSessionsQuery(ROGER, null, null, null)).get(0).session().timeZone())
            .hasValue(new RecordingTimeZone("Europe/Madrid"));
    }

    @Test
    @DisplayName("VEL-49 — hasStoredSamples es falso sin muestras y verdadero con muestras")
    void tellsWhetherSamplesAreStored() {
        Session with = record.record(speedCommand(threeLaps().samples(), null)).session();
        Session without = record.record(speedCommand(threeLaps().samples(), null)).session();
        telemetry.store.remove(without.id());

        assertThat(list.get(ROGER, with.id()).hasStoredSamples()).isTrue();
        assertThat(list.get(ROGER, without.id()).hasStoredSamples()).isFalse();
    }

    @Test
    @DisplayName("VEL-55 — una subida con la zona «Mart/Olimp» se guarda igualmente, sin zona")
    void invalidTimeZoneIsDropped() {
        List<SampleDTO> samples = threeLaps().samples().stream()
            .map(s -> new SampleDTO(s.timeMillis(), s.position().latitude(), s.position().longitude(), s.speedMps(), s.accuracyMeters(), null, null, null, null))
            .toList();
        RecordSessionRequestDTO dto = new RecordSessionRequestDTO(SpeedFixture.VENUE_ID.value().toString(), null,
            SpeedFixture.LAYOUT_ID.value().toString(), null, R6.motorbikeId().value().toString(), null, null, null,
            null, null, null, "Mart/Olimp", samples);

        Session session = record.record(dto.toCommand(SessionId.newId(), ROGER)).session();

        assertThat(sessions.findById(session.id()).orElseThrow().timeZone()).isEmpty();
    }

    @Test
    @DisplayName("VEL-64 — sin muestras: recalcular y las trazas dan «sin muestras», sin llamar al catálogo y sin cambiar la sesión")
    void sessionWithoutSamples() {
        Session session = record.record(speedCommand(threeLaps().samples(), null)).session();
        telemetry.store.remove(session.id());
        catalog.mustNotBeCalled = true;

        assertThatThrownBy(() -> manage.recalculate(ROGER, session.id())).isInstanceOf(SessionHasNoSamplesException.class);
        assertThatThrownBy(() -> analysis.trace(ROGER, session.id(), 1)).isInstanceOf(SessionHasNoSamplesException.class);
        assertThatThrownBy(() -> analysis.idealTrace(ROGER, session.id())).isInstanceOf(SessionHasNoSamplesException.class);
        Session stored = sessions.findById(session.id()).orElseThrow();
        assertThat(stored.timing()).isEqualTo(session.timing());
        assertThat(stored.updatedAt()).isEqualTo(session.updatedAt());
    }

    @Test
    @DisplayName("Traza de una vuelta que no existe en una sesión sin muestras: primero vuelta no encontrada (D9)")
    void missingLapBeforeMissingSamples() {
        Session session = record.record(speedCommand(threeLaps().samples(), null)).session();
        telemetry.store.remove(session.id());

        assertThatThrownBy(() -> analysis.trace(ROGER, session.id(), 99)).isInstanceOf(LapNotFoundException.class);
    }

    private static Ride threeLaps() {
        return SpeedFixture.ride(1).laps(3).lap(1, 80, 250).lap(2, 78, 248).lap(3, 75, 245);
    }

    private static RecordSessionCommand speedCommand(List<TelemetrySample> samples, RecordingTimeZone timeZone) {
        return new RecordSessionCommand(SessionId.newId(), ROGER, SpeedFixture.VENUE_ID, SpeedFixture.LAYOUT_ID,
            R6.motorbikeId(), "Oval", Conditions.UNKNOWN, null, timeZone, samples);
    }

    /** Como se guardó antes de la V3: mismas vueltas, sin velocidad, y modificada hace tiempo. */
    private Session stripSpeeds(Session recorded) {
        return reconstituteWith(recorded, recorded.timing().laps().stream()
            .map(l -> new Lap(l.number(), l.startedAt(), l.durationMillis(), l.sectorMillis(), l.distanceMeters(), l.validity(), null, null))
            .toList());
    }

    /** Como se guardó antes de la v0.3: con rango y sin saber si tiene parada ({@code hasStop} nulo). */
    private Session asOldVersion(Session recorded, boolean unknownStops) {
        return reconstituteWith(recorded, recorded.timing().laps().stream()
            .map(l -> new Lap(l.number(), l.startedAt(), l.durationMillis(), l.sectorMillis(), l.distanceMeters(), l.validity(),
                l.speed(), unknownStops ? null : l.hasStop()))
            .toList());
    }

    private Session reconstituteWith(Session recorded, List<Lap> laps) {
        Session old = Session.reconstitute(recorded.id(), recorded.riderId(), recorded.layout(), recorded.motorbike(), recorded.name(),
            recorded.conditions(), recorded.notes(), null, recorded.startedAt(), recorded.endedAt(),
            new LapTiming(laps, recorded.timing().sectorCount(), recorded.timing().reversedDirection()),
            recorded.createdAt(), LONG_AGO);
        sessions.save(old);
        return old;
    }

    private static RecordSessionCommand command(SessionId id, RiderId rider, DoubleUnaryOperator profile) {
        return new RecordSessionCommand(id, rider, VenueId.of("10000000-0000-4000-8000-000000000009"), LAYOUT.layoutId(),
            R6.motorbikeId(), "Tanda tarde", new Conditions(24, TrackCondition.DRY), null, null, ride(3, profile, 1, 2, false, 1));
    }

    static final class InMemorySessions implements SessionRepositoryPort {
        final Map<SessionId, Session> store = new HashMap<>();

        @Override
        public void save(Session session) {
            store.put(session.id(), session);
        }

        @Override
        public Optional<Session> findById(SessionId id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public List<Session> findByRider(RiderId riderId) {
            List<Session> result = new ArrayList<>(store.values().stream().filter(s -> s.isOwnedBy(riderId)).toList());
            result.sort(Comparator.comparing(Session::startedAt).reversed());
            return result;
        }

        @Override
        public void delete(SessionId id) {
            store.remove(id);
        }

        @Override
        public List<SessionId> findIdsWithLapsLackingSpeed() {
            return store.values().stream().filter(Session::lacksLapSpeeds).map(Session::id).toList();
        }

        @Override
        public Optional<Double> shortestValidNetworkLapMeters(TrackId trackId) {
            return byTrack(trackId).stream()
                .filter(s -> s.timingModel() == com.ridei.sessions.domain.model.TimingModel.NETWORK)
                .flatMap(s -> s.timing().validLaps().stream())
                .map(Lap::distanceMeters).min(Double::compare);
        }

        @Override
        public List<Session> findByPreviousSession(SessionId previous) {
            return store.values().stream().filter(s -> previous.equals(s.continuation().previousSessionId())).toList();
        }

        @Override
        public List<Session> findByTrack(TrackId trackId) {
            return byTrack(trackId);
        }

        @Override
        public List<Session> findByVenue(com.ridei.sessions.domain.model.VenueId venueId) {
            return store.values().stream()
                .filter(s -> s.association().venue() != null && s.association().venue().id().equals(venueId))
                .sorted(Comparator.comparing(Session::startedAt)).toList();
        }

        @Override
        public List<Session> findWithoutVenueIntersecting(com.ridei.sessions.domain.model.TraceBounds area) {
            return store.values().stream()
                .filter(s -> s.association().venue() == null && s.association().fixedLevel() == com.ridei.sessions.domain.model.FixedLevel.NONE)
                .filter(s -> {
                    var b = s.processing().bounds();
                    return b != null && b.minLatitude() <= area.maxLatitude() && b.maxLatitude() >= area.minLatitude()
                        && b.minLongitude() <= area.maxLongitude() && b.maxLongitude() >= area.minLongitude();
                })
                .sorted(Comparator.comparing(Session::startedAt)).toList();
        }

        @Override
        public List<SessionId> findLackingTrackRef() {
            return store.values().stream().filter(s -> s.association().track() == null && s.association().layout() != null)
                .map(Session::id).toList();
        }

        private List<Session> byTrack(TrackId trackId) {
            return store.values().stream()
                .filter(s -> s.association().track() != null && s.association().track().id().equals(trackId))
                .sorted(Comparator.comparing(Session::startedAt)).toList();
        }
    }

    static final class InMemoryTelemetry implements TelemetryRepositoryPort {
        final Map<SessionId, Telemetry> store = new HashMap<>();

        @Override
        public void save(SessionId sessionId, Telemetry value) {
            store.put(sessionId, value);
        }

        @Override
        public Optional<Telemetry> findBySessionId(SessionId sessionId) {
            return Optional.ofNullable(store.get(sessionId));
        }

        @Override
        public boolean existsBySessionId(SessionId sessionId) {
            return store.containsKey(sessionId);
        }
    }
}
