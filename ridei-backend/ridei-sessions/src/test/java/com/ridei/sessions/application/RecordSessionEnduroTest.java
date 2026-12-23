package com.ridei.sessions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.port.in.ProcessQueuedSessionUseCase.JobFailedException;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.MoiaFixture.Altitude;
import com.ridei.sessions.domain.MoiaFixture.Leg;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.CatalogMerge;
import com.ridei.sessions.domain.model.ContinuationIds;
import com.ridei.sessions.domain.model.EngineHoursOrigin;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteGate;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.domain.port.out.GaragePort;

class RecordSessionEnduroTest {

    static final RiderId ROGER = RiderId.of("50000000-0000-4000-8000-000000000001");
    static final RiderId OTHER = RiderId.of("50000000-0000-4000-8000-000000000002");
    static final MotorbikeSnapshot KTM = new MotorbikeSnapshot(
        MotorbikeId.of("40000000-0000-4000-8000-000000000002"), "KTM 300 EXC", "ENDURO", "OFF_ROAD");
    static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

    static final VenueRef MOIA_REF = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000001"), "Enduro Moià");
    static final TrackRef CORRIOLS = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000001"), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);
    static final SiteGate GATE = new SiteGate(UUID.fromString("30000000-0000-4000-8000-000000000001"),
        Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT), GateStatus.VERIFIED);
    static final SiteVenue MOIA = new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER),
        Polygon.of(MoiaFixture.PADDOCK), List.of(new SiteTrack(CORRIOLS, null, GATE, false, List.of())));

    /** Un circuit tancat al mateix lloc, amb dues pistes sense àrees (END-75 a). */
    static final TrackRef MX = new TrackRef(TrackId.of("20000000-0000-4000-8000-000000000002"), "MX", "MOTOCROSS", TrackType.CLOSED_CIRCUIT);
    static final TrackRef KARTING = new TrackRef(TrackId.of("20000000-0000-4000-8000-000000000003"), "Karting", "SUPERMOTO", TrackType.CLOSED_CIRCUIT);
    static final LayoutId NACIONAL = LayoutId.of("30000000-0000-4000-8000-000000000002");
    static final SiteVenue TWO_TRACKS = new SiteVenue(new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000004"), "Dues pistes"),
        MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), null, List.of(
            new SiteTrack(MX, null, null, false, List.of(new SiteLayout(NACIONAL, "Nacional", true, null))),
            new SiteTrack(KARTING, null, null, false, List.of())));

    InMemorySessions sessions;
    InMemoryTelemetry telemetry;
    ProcessingTestKit kit;
    RecordSessionService record;
    ManageSessionService manage;

    void setUp(SiteVenue... venues) {
        setUp(ProcessingTestKit.FakeSiteCatalog.of(venues));
    }

    /** Catàleg que canvia durant el test. */
    void setUp(java.util.concurrent.atomic.AtomicReference<SiteVenue> venue) {
        setUp(new ProcessingTestKit.FakeSiteCatalog(() -> List.of(venue.get())));
    }

    void setUp(ProcessingTestKit.FakeSiteCatalog catalog) {
        sessions = new InMemorySessions();
        telemetry = new InMemoryTelemetry();
        kit = new ProcessingTestKit(sessions, telemetry, catalog, Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        manage = kit.manageService();
    }

    @BeforeEach
    void moia() {
        setUp(MOIA);
    }

    static RecordSessionCommand upload(SessionId id, RiderId rider, VenueId venue, TrackId track, LayoutId layout, FixedLevel fixed,
                                       SessionId continues, List<TelemetrySample> samples) {
        return new RecordSessionCommand(id, rider, venue, track, layout, fixed, KTM.motorbikeId(), null, null, null, null, continues,
            null, List.of(), samples);
    }

    static RecordSessionCommand atMoia(SessionId id, List<TelemetrySample> samples) {
        return upload(id, ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null, null, samples);
    }

    /** 7,2 h seguides: 16 voltes de 10 km a Moià. */
    @Test
    @DisplayName("END-100 i pla §0.10 — un reprocessament aparcat torna la sessió a PROCESSED amb els resultats d'abans")
    void parkedReprocessKeepsPreviousResults() {
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        Session processed = sessions.store.get(id);
        int laps = processed.timing().laps().size();
        kit.reprocessor.reprocessTrack(CORRIOLS.id());
        assertThat(sessions.store.get(id).processingState()).isEqualTo(ProcessingState.REPROCESSING);

        SessionProcessingService broken = kit.processingService(failingCatalog(new IllegalStateException("bug")));
        JobFailedException failure = catchThrowableOfType(() -> broken.processNext(CORRIOLS.id()), JobFailedException.class);
        broken.recordFailure(failure.job(), false);

        assertThat(sessions.store.get(id).processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(sessions.store.get(id).timing().laps()).hasSize(laps);
        assertThat(kit.queue.jobs).isEmpty();
    }

    private static SiteCatalogPort failingCatalog(RuntimeException failure) {
        return new SiteCatalogPort() {
            @Override
            public java.util.Optional<SiteVenue> findSite(VenueId venueId) {
                throw failure;
            }

            @Override
            public List<SiteVenue> findNearby(com.ridei.sessions.domain.model.GeoPoint center, double radiusKm) {
                throw failure;
            }
        };
    }

    static List<TelemetrySample> sevenHours() {
        Vector p = new Vector(0, 0);
        List<Vector> loop = List.of(p, new Vector(0, 1250), new Vector(-2500, 1250), new Vector(-2500, -1250), new Vector(0, -1250), p);
        List<Leg> legs = new ArrayList<>();
        legs.add(Leg.moving(List.of(new Vector(0, -200), p), 32));
        for (int i = 0; i < 16; i++) legs.add(Leg.moving(loop, 1620));
        legs.add(Leg.moving(List.of(p, new Vector(0, 200)), 32));
        return MoiaFixture.generate(legs, Altitude.NONE, 59);
    }

    @Test
    @DisplayName("END-02 i C§1.7 — pujada a una pista lliure: es processa a la mateixa petició (201), amb voltes i hores de motor")
    void processedNow() {
        RecordSessionResult result = record.record(atMoia(SessionId.newId(), MoiaFixture.session()));

        assertThat(result.created()).isTrue();
        assertThat(result.pending()).isFalse();
        Session session = result.session();
        assertThat(session.processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(session.timingModel()).isEqualTo(TimingModel.NETWORK);
        assertThat(session.timing().laps()).hasSize(3);
        assertThat(kit.engineHours.store.get(session.id()).millis()).isEqualTo(session.processing().metrics().movingMillis());
        assertThat(kit.engineHours.store.get(session.id()).origin()).isEqualTo(EngineHoursOrigin.MEASURED);
        assertThat(kit.gates.crossings.get(session.id())).isNotEmpty();
    }

    @Test
    @DisplayName("END-100 i D2 — pista ocupada: es desa PENDING (202), amb l'associació i la moto, sense mètriques ni voltes, i encuada")
    void busyTrackIsQueued() {
        kit.queue.busy.add(CORRIOLS.id());

        RecordSessionResult result = record.record(atMoia(SessionId.newId(), MoiaFixture.session()));

        assertThat(result.created()).isTrue();
        assertThat(result.pending()).isTrue();
        Session session = result.session();
        assertThat(session.processingState()).isEqualTo(ProcessingState.PENDING);
        assertThat(session.association().track()).isEqualTo(CORRIOLS);
        assertThat(session.processing().metrics()).isNull();
        assertThat(session.timing().laps()).isEmpty();
        assertThat(kit.queue.jobs).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(session.id()));
        assertThat(kit.engineHours.store).isEmpty();

        // Una pujada posterior a la mateixa pista, ja lliure, també espera: hi ha una feina pendent (R79).
        kit.queue.busy.clear();
        RecordSessionResult second = record.record(atMoia(SessionId.newId(), MoiaFixture.session()));
        assertThat(second.pending()).isTrue();
        assertThat(kit.queue.jobs).hasSize(2);
    }

    @Test
    @DisplayName("END-100 i R79 — el worker processa les feines encuades d'una en una, per ordre d'arribada, amb les hores; tornar-hi no fa res")
    void queuedJobsAreProcessedInOrder() {
        kit.queue.busy.add(CORRIOLS.id());
        SessionId first = SessionId.newId();
        SessionId second = SessionId.newId();
        record.record(atMoia(first, MoiaFixture.session()));
        record.record(atMoia(second, MoiaFixture.session()));
        kit.queue.busy.clear();
        SessionProcessingService worker = kit.processingService(kit.catalog);

        assertThat(worker.tracksWithReadyJobs()).containsExactly(CORRIOLS.id());
        assertThat(worker.processNext(CORRIOLS.id())).isTrue();
        assertThat(sessions.store.get(first).processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(sessions.store.get(second).processingState()).isEqualTo(ProcessingState.PENDING);
        assertThat(worker.processNext(CORRIOLS.id())).isTrue();

        assertThat(sessions.store.get(second).processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(sessions.store.get(second).timing().laps()).isNotEmpty();
        assertThat(kit.engineHours.store.keySet()).containsExactly(first, second);
        assertThat(kit.queue.jobs).isEmpty();
        assertThat(worker.processNext(CORRIOLS.id())).isFalse();
        assertThat(worker.tracksWithReadyJobs()).isEmpty();
    }

    @Test
    @DisplayName("END-100 i pla §0.10 — un error de processament aparca la feina i la pista continua; circuits caigut la reintenta més tard i la pista espera")
    void failedJobsAreParkedOrRetried() {
        kit.queue.busy.add(CORRIOLS.id());
        SessionId first = SessionId.newId();
        SessionId second = SessionId.newId();
        record.record(atMoia(first, MoiaFixture.session()));
        record.record(atMoia(second, MoiaFixture.session()));
        kit.queue.busy.clear();

        SessionProcessingService broken = kit.processingService(failingCatalog(new IllegalStateException("bug")));
        JobFailedException failure = catchThrowableOfType(() -> broken.processNext(CORRIOLS.id()), JobFailedException.class);
        assertThat(failure.job().sessionId()).isEqualTo(first);
        broken.recordFailure(failure.job(), false);
        assertThat(kit.queue.parked).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(first));
        assertThat(sessions.store.get(first).processingState()).isEqualTo(ProcessingState.PENDING);

        SessionProcessingService worker = kit.processingService(kit.catalog);
        assertThat(worker.processNext(CORRIOLS.id())).isTrue();
        assertThat(sessions.store.get(second).processingState()).isEqualTo(ProcessingState.PROCESSED);

        kit.queue.busy.add(CORRIOLS.id());
        SessionId third = SessionId.newId();
        record.record(atMoia(third, MoiaFixture.session()));
        kit.queue.busy.clear();
        SessionProcessingService down = kit.processingService(
            failingCatalog(new com.ridei.sessions.domain.exception.ExternalServiceUnavailableException("circuits", null)));
        JobFailedException unavailable = catchThrowableOfType(() -> down.processNext(CORRIOLS.id()), JobFailedException.class);
        down.recordFailure(unavailable.job(), true);

        assertThat(kit.queue.jobs).singleElement().satisfies(job -> {
            assertThat(job.sessionId()).isEqualTo(third);
            assertThat(job.attempts()).isEqualTo(1);
        });
        assertThat(down.tracksWithReadyJobs()).isEmpty();
        assertThat(worker.processNext(CORRIOLS.id())).isFalse();
        assertThat(sessions.store.get(third).processingState()).isEqualTo(ProcessingState.PENDING);
    }

    @Test
    @DisplayName("END-59 — una gravació de 7 h es parteix en dues continuacions enllaçades, sense perdre mostres; cada una aporta les seves hores; el reintent no crea res")
    void longRecordingIsSplit() {
        SessionId id = SessionId.newId();
        List<TelemetrySample> samples = sevenHours();

        RecordSessionResult result = record.record(atMoia(id, samples));

        SessionId next = ContinuationIds.of(id, 1);
        assertThat(sessions.store).containsOnlyKeys(id, next);
        assertThat(result.session().continuation().nextSessionId()).isEqualTo(next);
        Session second = sessions.store.get(next);
        assertThat(second.continuation().previousSessionId()).isEqualTo(id);
        assertThat(second.continuation().nextSessionId()).isNull();
        assertThat(telemetry.store.get(id).samples().size() + telemetry.store.get(next).samples().size())
            .isEqualTo(com.ridei.sessions.domain.model.Telemetry.recorded(samples).samples().size());
        assertThat(result.session().endedAt().toEpochMilli() - result.session().startedAt().toEpochMilli()).isLessThanOrEqualTo(6 * 3_600_000L);
        assertThat(kit.engineHours.store).containsOnlyKeys(id, next);

        RecordSessionResult retry = record.record(atMoia(id, samples));
        assertThat(retry.created()).isFalse();
        assertThat(sessions.store).hasSize(2);
    }

    @Test
    @DisplayName("R63 — continuesSessionId: d'un altre pilot s'ignora en silenci; del mateix pilot, les enllaça totes dues")
    void continuesSession() {
        Session mine = record.record(atMoia(SessionId.newId(), MoiaFixture.session())).session();
        Session theirs = record.record(upload(SessionId.newId(), OTHER, MOIA_REF.id(), CORRIOLS.id(), null, null, null,
            MoiaFixture.session())).session();

        Session afterMine = record.record(upload(SessionId.newId(), ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null, mine.id(),
            MoiaFixture.session())).session();
        Session afterTheirs = record.record(upload(SessionId.newId(), ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null, theirs.id(),
            MoiaFixture.session())).session();

        assertThat(afterMine.continuation().previousSessionId()).isEqualTo(mine.id());
        assertThat(sessions.store.get(mine.id()).continuation().nextSessionId()).isEqualTo(afterMine.id());
        assertThat(afterTheirs.continuation().previousSessionId()).isNull();
        assertThat(sessions.store.get(theirs.id()).continuation().nextSessionId()).isNull();
    }

    @Test
    @DisplayName("END-46, C§1.7 i C§1.8 — continuesSessionId no serveix per saber si un id existeix: inexistent o d'un altre pilot, el detall i la llista no el mostren; quan el pilot puja l'anterior, sí")
    void continuationIsNotAnExistenceOracle() {
        ListSessionsService reads = new ListSessionsService(sessions, telemetry);
        Session theirs = record.record(upload(SessionId.newId(), OTHER, MOIA_REF.id(), CORRIOLS.id(), null, null, null,
            MoiaFixture.session())).session();
        SessionId notYetUploaded = SessionId.newId();

        SessionId afterTheirs = SessionId.newId();
        SessionId afterMissing = SessionId.newId();
        record.record(upload(afterTheirs, ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null, theirs.id(), MoiaFixture.session()));
        record.record(upload(afterMissing, ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null, notYetUploaded, MoiaFixture.session()));

        assertThat(reads.get(ROGER, afterTheirs).continuation().previousSessionId()).isNull();
        assertThat(reads.get(ROGER, afterMissing).continuation().previousSessionId()).isNull();
        assertThat(reads.list(new ListSessionsQuery(ROGER, null, null, null)))
            .allSatisfy(item -> assertThat(item.continuation().previousSessionId()).isNull());
        assertThat(sessions.store.get(theirs.id()).continuation().nextSessionId()).isNull();

        // Un altre pilot puja una sessió amb aquell id: continua sense sortir.
        record.record(upload(notYetUploaded, OTHER, MOIA_REF.id(), CORRIOLS.id(), null, null, null, MoiaFixture.session()));
        assertThat(reads.get(ROGER, afterMissing).continuation().previousSessionId()).isNull();
        assertThat(reads.get(OTHER, notYetUploaded).continuation().nextSessionId()).isNull();

        // R63: l'anterior del mateix pilot pujada més tard sí que s'enllaça i es mostra.
        SessionId mineLater = SessionId.newId();
        SessionId afterMineLater = SessionId.newId();
        record.record(upload(afterMineLater, ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null, mineLater, MoiaFixture.session()));
        record.record(upload(mineLater, ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null, null, MoiaFixture.session()));
        assertThat(reads.get(ROGER, afterMineLater).continuation().previousSessionId()).isEqualTo(mineLater);
        assertThat(reads.get(ROGER, mineLater).continuation().nextSessionId()).isEqualTo(afterMineLater);
    }

    @Test
    @DisplayName("END-24 c — esborrar la sessió treu la seva aportació d'hores i deixa a null l'enllaç de la continuació veïna")
    void deleteRemovesHoursAndLinks() {
        SessionId id = SessionId.newId();
        record.record(atMoia(id, sevenHours()));
        SessionId next = ContinuationIds.of(id, 1);

        manage.delete(ROGER, next);

        assertThat(kit.engineHours.store).containsOnlyKeys(id);
        assertThat(sessions.store.get(id).continuation().nextSessionId()).isNull();
    }

    @Test
    @DisplayName("END-17 — sessió sense recinte: mètriques amb el perfil off-road i hores de motor, sense voltes")
    void noVenue() {
        setUp(new SiteVenue(new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000005"), "Lluny"), MoiaFixture.at(40_000, 0),
            null, null, List.of(new SiteTrack(KARTING, null, null, false, List.of()))));

        Session session = record.record(upload(SessionId.newId(), ROGER, null, null, null, null, null, MoiaFixture.session())).session();

        assertThat(session.association().status()).isEqualTo(AssociationStatus.NO_VENUE);
        assertThat(session.processing().profile()).isEqualTo(com.ridei.sessions.domain.model.ProcessingProfile.OFF_ROAD);
        assertThat(session.processing().metrics().movingMillis()).isPositive();
        assertThat(session.timing().laps()).isEmpty();
        assertThat(kit.engineHours.store).containsKey(session.id());
    }

    @Test
    @DisplayName("END-75 a — associada pel backend a un recinte amb dues pistes: pendent de triar pista, amb un avís i hores de motor")
    void pendingTrackNotice() {
        setUp(TWO_TRACKS);

        Session session = record.record(upload(SessionId.newId(), ROGER, null, null, null, null, null, MoiaFixture.session())).session();

        assertThat(session.association().status()).isEqualTo(AssociationStatus.PENDING_TRACK);
        assertThat(kit.notices.ofType(NoticeType.TRACK_CHOICE_NEEDED)).singleElement()
            .satisfies(n -> assertThat(n.sessionIds()).containsExactly(session.id()));
        assertThat(kit.engineHours.store).containsKey(session.id());
    }

    static SiteVenue twoTracksWith(List<SiteLayout> mxLayouts) {
        return new SiteVenue(TWO_TRACKS.ref(), MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), null, List.of(
            new SiteTrack(MX, null, null, false, mxLayouts), new SiteTrack(KARTING, null, null, false, List.of())));
    }

    @Test
    @DisplayName("C§1.8 recalculate (decisió 2026-12-22) — el traçat fixat s'ha fusionat: el recàlcul segueix la fusió com el pas 0 de la pujada, continua fixat i no falla")
    void recalculateFollowsLayoutMerge() {
        java.util.concurrent.atomic.AtomicReference<SiteVenue> catalog = new java.util.concurrent.atomic.AtomicReference<>(TWO_TRACKS);
        setUp(catalog);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));

        LayoutId survivor = LayoutId.of("30000000-0000-4000-8000-000000000088");
        catalog.set(twoTracksWith(List.of(new SiteLayout(survivor, "Nacional (nou)", true, null))));
        kit.merges.saveLayoutMerge(NACIONAL, new CatalogMerge(TWO_TRACKS.id(), MX.id(), survivor));

        Session recalculated = manage.recalculate(ROGER, id);

        assertThat(recalculated.association().layout().id()).isEqualTo(survivor);
        assertThat(recalculated.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(recalculated.association().track()).isEqualTo(MX);
        assertThat(sessions.store.get(id).association().layout().id()).isEqualTo(survivor);
    }

    @Test
    @DisplayName("C§1.7 pas 0 — un traçat fusionat se segueix fins al que es queda, i continua fixat")
    void followsLayoutMerge() {
        setUp(TWO_TRACKS);
        LayoutId merged = LayoutId.of("30000000-0000-4000-8000-000000000077");
        kit.merges.saveLayoutMerge(merged, new CatalogMerge(TWO_TRACKS.id(), MX.id(), NACIONAL));

        Session session = record.record(upload(SessionId.newId(), ROGER, TWO_TRACKS.id(), null, merged, null, null,
            MoiaFixture.session())).session();

        assertThat(session.association().layout().id()).isEqualTo(NACIONAL);
        assertThat(session.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(session.association().track()).isEqualTo(MX);
    }

    // ── Cobertura de la verificació (2026-12-22) ────────────────────────────────────────

    static final SiteVenue MOIA_WITHOUT_GATE = new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER),
        Polygon.of(MoiaFixture.PADDOCK), List.of(new SiteTrack(CORRIOLS, null, null, false, List.of())));

    @Test
    @DisplayName("END-09 — TRAIL_NETWORK sense porta i una sessió que no passa mai dues vegades pel mateix punt: mètriques i hores, cap volta, cap proposta")
    void noGateNoRepeatedPasses() {
        setUp(MOIA_WITHOUT_GATE);
        // Un recorregut obert cap al nord-oest, sense tornar enrere.
        List<TelemetrySample> samples = MoiaFixture.generate(List.of(
            Leg.moving(List.of(new Vector(0, -200), new Vector(0, 1200), new Vector(-1500, 2500)), 1200, 120),
            Leg.still(new Vector(-1500, 2500), 120),
            Leg.moving(List.of(new Vector(-1500, 2500), new Vector(-2400, 2900)), 600)), Altitude.BAROMETER_AND_GPS, 9);

        Session session = record.record(upload(SessionId.newId(), ROGER, MOIA_REF.id(), CORRIOLS.id(), null, FixedLevel.TRACK, null, samples))
            .session();

        assertThat(session.processing().metrics()).isNotNull();
        assertThat(session.processing().metrics().movingMillis()).isPositive();
        assertThat(session.processing().metrics().distanceMeters()).isPositive();
        assertThat(session.timing().laps()).isEmpty();
        assertThat(session.processing().gateProposal()).isNull();
        assertThat(kit.engineHours.store.get(session.id()).millis()).isEqualTo(session.processing().metrics().movingMillis());
    }

    @Test
    @DisplayName("END-23 i C§1.7 — sense altitudeSource, la font és BAROMETER si alguna mostra porta baroAlt, GPS si només alt, i NONE si cap")
    void defaultAltitudeSource() {
        Session barometer = record.record(atMoia(SessionId.newId(), MoiaFixture.session(Altitude.BAROMETER_AND_GPS))).session();
        Session gps = record.record(atMoia(SessionId.newId(), MoiaFixture.session(Altitude.GPS_ONLY))).session();
        Session none = record.record(atMoia(SessionId.newId(), MoiaFixture.session(Altitude.NONE))).session();

        assertThat(barometer.processing().metrics().altitudeSource()).isEqualTo(com.ridei.sessions.domain.model.AltitudeSource.BAROMETER);
        assertThat(gps.processing().metrics().altitudeSource()).isEqualTo(com.ridei.sessions.domain.model.AltitudeSource.GPS);
        assertThat(none.processing().metrics().altitudeSource()).isEqualTo(com.ridei.sessions.domain.model.AltitudeSource.NONE);
    }

    @Test
    @DisplayName("END-51 — sessió en una pista de trial sense traçat: es grava, té mètriques amb la parada off-road, cap volta ni model de cronometratge, i aporta hores")
    void trialSession() {
        TrackRef trial = new TrackRef(TrackId.of("20000000-0000-4000-8000-0000000000e1"), "Zones", "TRIAL", TrackType.CLOSED_CIRCUIT);
        setUp(new SiteVenue(new VenueRef(VenueId.of("10000000-0000-4000-8000-0000000000e1"), "Trial"), MoiaFixture.ORIGIN,
            Polygon.of(MoiaFixture.PERIMETER), null, List.of(new SiteTrack(trial, null, null, false, List.of()))));
        List<TelemetrySample> samples = MoiaFixture.generate(List.of(
            Leg.moving(List.of(new Vector(0, 0), new Vector(0, 300)), 300, 60),
            Leg.still(new Vector(0, 300), 600),
            Leg.moving(List.of(new Vector(0, 300), new Vector(-300, 300)), 300),
            Leg.still(new Vector(-300, 300), 600),
            Leg.moving(List.of(new Vector(-300, 300), new Vector(-300, 0)), 300)), Altitude.BAROMETER_AND_GPS, 51);

        Session session = record.record(upload(SessionId.newId(), ROGER, VenueId.of("10000000-0000-4000-8000-0000000000e1"), trial.id(), null,
            FixedLevel.TRACK, null, samples)).session();

        assertThat(session.timingModel()).isEqualTo(TimingModel.NONE);
        assertThat(session.processing().profile()).isEqualTo(com.ridei.sessions.domain.model.ProcessingProfile.OFF_ROAD);
        assertThat(session.processing().stops()).hasSize(2);
        assertThat(session.processing().metrics().movingMillis()).isCloseTo(15 * 60_000L, org.assertj.core.api.Assertions.within(20_000L));
        assertThat(session.processing().metrics().durationMillis()).isEqualTo(35 * 60_000L);
        assertThat(session.processing().metrics().distanceMeters()).isCloseTo(900L, org.assertj.core.api.Assertions.within(90L));
        assertThat(session.processing().metrics().elevationGainMeters()).isCloseTo(60L, org.assertj.core.api.Assertions.within(6L));
        assertThat(session.timing().laps()).isEmpty();
        assertThat(session.processing().gateProposal()).isNull();
        assertThat(kit.engineHours.store.get(session.id()).millis()).isEqualTo(session.processing().metrics().movingMillis());
    }

    @Test
    @DisplayName("END-78 (a/c) — parada de dinar amb pausa enmig d'una volta: la volta és amb parada i no té cap forat (R69 no s'hi aplica)")
    void lunchStopInsideALap() {
        Vector p = new Vector(0, 0);
        List<Vector> firstHalf = List.of(p, new Vector(0, 1250), new Vector(-2500, 1250));
        Vector lunch = new Vector(-2500, 1250);
        List<Vector> secondHalf = List.of(lunch, new Vector(-2500, -1250), new Vector(0, -1250), p);
        List<Vector> loop = List.of(p, new Vector(0, 1250), new Vector(-2500, 1250), new Vector(-2500, -1250), new Vector(0, -1250), p);
        List<Leg> legs = new ArrayList<>();
        legs.add(Leg.moving(List.of(new Vector(0, -200), p), 32));
        legs.add(Leg.moving(loop, 1620));
        legs.add(Leg.moving(firstHalf, 810));
        legs.add(Leg.still(lunch, 1800));
        legs.add(Leg.gap(List.of(lunch), 3600));
        legs.add(Leg.moving(secondHalf, 810));
        legs.add(Leg.moving(loop, 1620));
        legs.add(Leg.moving(List.of(p, new Vector(0, 200)), 32));
        List<TelemetrySample> samples = MoiaFixture.generate(legs, Altitude.NONE, 78);
        Instant pauseFrom = MoiaFixture.START.plusSeconds(32 + 1620 + 810 + 1800);
        Instant pauseTo = pauseFrom.plusSeconds(3600);

        Session session = record.record(new RecordSessionCommand(SessionId.newId(), ROGER, MOIA_REF.id(), CORRIOLS.id(), null, null,
            KTM.motorbikeId(), null, null, null, null, null, null, List.of(new com.ridei.sessions.domain.model.Pause(pauseFrom, pauseTo)),
            samples)).session();

        com.ridei.sessions.domain.model.Lap lunchLap = session.timing().laps().stream()
            .filter(lap -> lap.startedAt().isBefore(pauseFrom) && lap.endedAt().isAfter(pauseTo)).findFirst().orElseThrow();
        assertThat(lunchLap.hasStop()).isTrue();
        assertThat(lunchLap.validity()).isNotEqualTo(com.ridei.sessions.domain.model.LapValidity.GPS_GAP);
        assertThat(lunchLap.durationMillis()).isNotNull();
    }
}
