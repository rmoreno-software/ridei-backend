package com.ridei.sessions.application;

import static com.ridei.sessions.application.RecordSessionEnduroTest.CORRIOLS;
import static com.ridei.sessions.application.RecordSessionEnduroTest.GATE;
import static com.ridei.sessions.application.RecordSessionEnduroTest.KARTING;
import static com.ridei.sessions.application.RecordSessionEnduroTest.KTM;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MOIA;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MOIA_REF;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MX;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NACIONAL;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NOW;
import static com.ridei.sessions.application.RecordSessionEnduroTest.ROGER;
import static com.ridei.sessions.application.RecordSessionEnduroTest.TWO_TRACKS;
import static com.ridei.sessions.application.RecordSessionEnduroTest.atMoia;
import static com.ridei.sessions.application.RecordSessionEnduroTest.upload;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.CatalogChange;
import com.ridei.sessions.domain.model.CatalogChangeType;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteGate;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.domain.port.out.GaragePort;

/** Consum del registre de canvis del catàleg (C§1.4, taula "Què en fa sessions"). */
class CatalogChangesConsumerTest {

    static final SiteVenue MOIA_NO_GATE = new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER),
        Polygon.of(MoiaFixture.PADDOCK), List.of(new SiteTrack(CORRIOLS, null, null, false, List.of())));
    static final LayoutId KART = LayoutId.of("30000000-0000-4000-8000-000000000005");
    static final LayoutId GP = LayoutId.of("30000000-0000-4000-8000-000000000006");
    /** Un polígon lluny de la traça de Moià (5 km a l'est). */
    static final Polygon FAR = Polygon.of(List.of(at(5000, -100), at(5200, -100), at(5200, 100), at(5000, 100)));

    final Map<VenueId, SiteVenue> catalogState = new LinkedHashMap<>();
    InMemorySessions sessions;
    InMemoryTelemetry telemetry;
    ProcessingTestKit kit;
    RecordSessionService record;
    CatalogChangesConsumer consumer;
    long seq;

    void setUp(SiteVenue... venues) {
        catalogState.clear();
        for (SiteVenue venue : venues) catalogState.put(venue.id(), venue);
        sessions = new InMemorySessions();
        telemetry = new InMemoryTelemetry();
        kit = new ProcessingTestKit(sessions, telemetry, new ProcessingTestKit.FakeSiteCatalog(catalogState::values),
            Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        consumer = kit.consumer();
    }

    @BeforeEach
    void moia() {
        setUp(MOIA_NO_GATE);
    }

    // ── Porta (R10, R53) ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("END-11 i R10 — GATE_CREATED encua les sessions de la pista; en processar-les tenen voltes i les mètriques no canvien")
    void gateCreatedReprocessesTheTrack() {
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        Session before = sessions.store.get(id);
        assertThat(before.timing().laps()).isEmpty();

        catalogState.put(MOIA.id(), MOIA);
        log(CatalogChangeType.GATE_CREATED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        assertThat(consumer.consumeBatch()).isEqualTo(1);

        assertThat(sessions.store.get(id).processingState()).isEqualTo(ProcessingState.REPROCESSING);
        assertThat(kit.queue.jobs).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(id));
        assertThat(kit.cursor.lastSeq).isEqualTo(seq);

        assertThat(kit.processingService(kit.catalog).processNext(CORRIOLS.id())).isTrue();
        Session after = sessions.store.get(id);
        assertThat(after.processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(after.timing().laps()).isNotEmpty();
        assertThat(after.processing().metrics()).isEqualTo(before.processing().metrics());
    }

    @Test
    @DisplayName("END-12 i R53 — GATE_VERIFIED no reprocessa: només passa l'estat de porta de les voltes a VERIFIED")
    void gateVerifiedOnlyUpdatesLapGateStatus() {
        SiteVenue pendingGate = new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK),
            List.of(new SiteTrack(CORRIOLS, null, new SiteGate(GATE.id(), GATE.line(), GateStatus.PENDING_REVIEW), false, List.of())));
        setUp(pendingGate);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        assertThat(sessions.store.get(id).timing().laps()).isNotEmpty()
            .allSatisfy(lap -> assertThat(lap.gateStatus()).isEqualTo(GateStatus.PENDING_REVIEW));
        List<Long> durations = sessions.store.get(id).timing().laps().stream().map(Lap::durationMillis).toList();

        catalogState.put(MOIA.id(), MOIA);
        log(CatalogChangeType.GATE_VERIFIED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(after.timing().laps()).allSatisfy(lap -> assertThat(lap.gateStatus()).isEqualTo(GateStatus.VERIFIED));
        assertThat(after.timing().laps().stream().map(Lap::durationMillis).toList()).isEqualTo(durations);
        assertThat(kit.queue.jobs).isEmpty();
    }

    @Test
    @DisplayName("END-62 i R67 — una sessió sense traça se salta sense error i no canvia")
    void sessionWithoutTraceIsSkipped() {
        setUp(MOIA);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        telemetry.store.remove(id);

        log(CatalogChangeType.GATE_MOVED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        consumer.consumeBatch();

        assertThat(sessions.store.get(id).processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(kit.queue.jobs).isEmpty();
        assertThat(kit.cursor.lastSeq).isEqualTo(seq);
    }

    @Test
    @DisplayName("C§1.4 — una entrada d'una pista sense sessions no fa res ni crida circuits")
    void changeWithoutSessionsDoesNothing() {
        kit.catalog.mustNotBeCalled = true;
        log(CatalogChangeType.GATE_FLIPPED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        log(CatalogChangeType.PADDOCK_CHANGED, MOIA_REF.id(), null, null, null);

        assertThat(consumer.consumeBatch()).isEqualTo(2);
        assertThat(kit.cursor.lastSeq).isEqualTo(seq);
    }

    @Test
    @DisplayName("C§1.4 — si circuits no respon, el lot falla i el cursor no avança")
    void circuitsDownKeepsTheCursor() {
        kit.changes.failure = new ExternalServiceUnavailableException("The circuits catalog", null);
        log(CatalogChangeType.GATE_CREATED, MOIA_REF.id(), CORRIOLS.id(), null, null);

        assertThatThrownBy(() -> consumer.consumeBatch()).isInstanceOf(ExternalServiceUnavailableException.class);
        assertThat(kit.cursor.lastSeq).isZero();
    }

    @Test
    @DisplayName("C§1.4 — GATE_PROPOSALS_CHANGED no reprocessa: actualitza el context de la pista de les sessions (deixa de proposar, R58)")
    void gateProposalsChangedUpdatesTheTrackContext() {
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        assertThat(sessions.store.get(id).processing().trackContext().gateProposalsDisabled()).isFalse();

        catalogState.put(MOIA.id(), new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER),
            Polygon.of(MoiaFixture.PADDOCK), List.of(new SiteTrack(CORRIOLS, null, null, true, List.of()))));
        log(CatalogChangeType.GATE_PROPOSALS_CHANGED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.processing().trackContext().gateProposalsDisabled()).isTrue();
        assertThat(after.processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(kit.queue.jobs).isEmpty();
    }

    // ── Paddock i àrees (R61, R62) ──────────────────────────────────────────────────────

    @Test
    @DisplayName("END-90 i R61 — PADDOCK_CHANGED només reprocessa les sessions de les pistes TRAIL_NETWORK del recinte")
    void paddockChangeOnlyReprocessesTrailNetworks() {
        SiteVenue mixed = new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK),
            List.of(new SiteTrack(CORRIOLS, null, GATE, false, List.of()),
                new SiteTrack(MX, FAR, null, false, List.of(new SiteLayout(NACIONAL, "Nacional", true, null)))));
        setUp(mixed);
        SessionId network = SessionId.newId();
        SessionId circuit = SessionId.newId();
        record.record(atMoia(network, MoiaFixture.session()));
        record.record(upload(circuit, ROGER, MOIA_REF.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));

        log(CatalogChangeType.PADDOCK_CHANGED, MOIA_REF.id(), null, null, null);
        consumer.consumeBatch();

        assertThat(kit.queue.jobs).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(network));
        assertThat(sessions.store.get(circuit).processingState()).isEqualTo(ProcessingState.PROCESSED);
    }

    @Test
    @DisplayName("R62 — TRACK_AREA_CHANGED torna a triar la pista de les sessions del recinte sense pista fixada")
    void trackAreaChangeChoosesTheTrackAgain() {
        setUp(TWO_TRACKS);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), null, null, FixedLevel.VENUE, null, MoiaFixture.session()));
        assertThat(sessions.store.get(id).association().status()).isEqualTo(AssociationStatus.PENDING_TRACK);

        catalogState.put(TWO_TRACKS.id(), new SiteVenue(TWO_TRACKS.ref(), TWO_TRACKS.pin(), TWO_TRACKS.perimeter(), null, List.of(
            new SiteTrack(MX, Polygon.of(MoiaFixture.PERIMETER), null, false, List.of(new SiteLayout(NACIONAL, "Nacional", true, null))),
            new SiteTrack(KARTING, FAR, null, false, List.of()))));
        log(CatalogChangeType.TRACK_AREA_CHANGED, TWO_TRACKS.id(), MX.id(), null, null);
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.association().track()).isEqualTo(MX);
        assertThat(after.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(after.association().fixedLevel()).isEqualTo(FixedLevel.VENUE);
    }

    // ── Traçats (R93) ───────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("END-94, END-95 a i END-98 — LAYOUT_CREATED: les pendents de traçat passen a triar-lo, amb un sol avís per pilot; un traçat ja triat no canvia; tornar a llegir l'entrada no duplica res")
    void layoutCreatedOffersTheChoiceOnce() {
        setUp(TWO_TRACKS);
        SessionId first = SessionId.newId();
        SessionId second = SessionId.newId();
        SessionId chosen = SessionId.newId();
        record.record(upload(first, ROGER, TWO_TRACKS.id(), KARTING.id(), null, FixedLevel.TRACK, null, MoiaFixture.session()));
        record.record(upload(second, ROGER, TWO_TRACKS.id(), KARTING.id(), null, FixedLevel.TRACK, null, MoiaFixture.session()));
        record.record(upload(chosen, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));
        assertThat(sessions.store.get(first).association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT);

        catalogState.put(TWO_TRACKS.id(), new SiteVenue(TWO_TRACKS.ref(), TWO_TRACKS.pin(), TWO_TRACKS.perimeter(), null, List.of(
            new SiteTrack(MX, null, null, false, List.of(new SiteLayout(NACIONAL, "Nacional", true, null), new SiteLayout(GP, "GP", false, null))),
            new SiteTrack(KARTING, null, null, false, List.of(new SiteLayout(KART, "Kart", true, null))))));
        log(CatalogChangeType.LAYOUT_CREATED, TWO_TRACKS.id(), KARTING.id(), KART, null);
        log(CatalogChangeType.LAYOUT_CREATED, TWO_TRACKS.id(), MX.id(), GP, null);
        consumer.consumeBatch();

        assertThat(sessions.store.get(first).association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(sessions.store.get(second).association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(sessions.store.get(first).association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
        assertThat(sessions.store.get(chosen).association().layout().id()).isEqualTo(NACIONAL);
        assertThat(kit.notices.ofType(NoticeType.LAYOUTS_AVAILABLE)).singleElement().satisfies(notice -> {
            assertThat(notice.layoutId()).isEqualTo(KART);
            assertThat(notice.sessionIds()).containsExactlyInAnyOrder(first, second);
        });
        assertThat(kit.queue.jobs).isEmpty();

        // Tornar-ho a llegir (§11 del funcional): el mateix resultat.
        long after = kit.cursor.lastSeq;
        kit.cursor.lastSeq = 0;
        consumer.consumeBatch();
        assertThat(kit.cursor.lastSeq).isEqualTo(after);
        assertThat(kit.notices.ofType(NoticeType.LAYOUTS_AVAILABLE)).hasSize(1);
        assertThat(kit.queue.jobs).isEmpty();
    }

    @Test
    @DisplayName("END-95 b — LAYOUT_GEOMETRY_CHANGED reprocessa les sessions del traçat, que continuen amb el mateix traçat")
    void layoutGeometryChangeReprocessesItsSessions() {
        setUp(TWO_TRACKS);
        SessionId id = SessionId.newId();
        SessionId other = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));
        record.record(upload(other, ROGER, TWO_TRACKS.id(), KARTING.id(), null, FixedLevel.TRACK, null, MoiaFixture.session()));

        log(CatalogChangeType.LAYOUT_GEOMETRY_CHANGED, TWO_TRACKS.id(), MX.id(), NACIONAL, null);
        consumer.consumeBatch();

        assertThat(kit.queue.jobs).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(id));
        assertThat(sessions.store.get(id).association().layout().id()).isEqualTo(NACIONAL);
    }

    // ── Fusions (R89) ───────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("R89 — LAYOUT_MERGED: la sessió passa al traçat que es queda, continua fixada, es reprocessa i la fusió es recorda")
    void layoutMergeMovesFixedSessions() {
        setUp(TWO_TRACKS);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));

        catalogState.put(TWO_TRACKS.id(), new SiteVenue(TWO_TRACKS.ref(), TWO_TRACKS.pin(), TWO_TRACKS.perimeter(), null, List.of(
            new SiteTrack(MX, null, null, false, List.of(new SiteLayout(GP, "GP", true, null))),
            new SiteTrack(KARTING, null, null, false, List.of()))));
        CatalogChange.Target target = new CatalogChange.Target(TWO_TRACKS.id(), MX.id(), GP);
        log(CatalogChangeType.LAYOUT_MERGED, TWO_TRACKS.id(), MX.id(), NACIONAL, target);
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.association().layout().id()).isEqualTo(GP);
        assertThat(after.association().layout().name()).isEqualTo("GP");
        assertThat(after.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(kit.merges.layouts).containsEntry(NACIONAL, target.asMerge());
        assertThat(kit.queue.jobs).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(id));
    }

    @Test
    @DisplayName("R89 — TRACK_MERGED: la sessió passa a la pista que es queda, continua fixada a pista i la fusió es recorda")
    void trackMergeMovesFixedSessions() {
        setUp(TWO_TRACKS);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), KARTING.id(), null, FixedLevel.TRACK, null, MoiaFixture.session()));

        catalogState.put(TWO_TRACKS.id(), new SiteVenue(TWO_TRACKS.ref(), TWO_TRACKS.pin(), TWO_TRACKS.perimeter(), null, List.of(
            new SiteTrack(MX, null, null, false, List.of(new SiteLayout(NACIONAL, "Nacional", true, null))))));
        CatalogChange.Target target = new CatalogChange.Target(TWO_TRACKS.id(), MX.id(), null);
        log(CatalogChangeType.TRACK_MERGED, TWO_TRACKS.id(), KARTING.id(), null, target);
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.association().track()).isEqualTo(MX);
        assertThat(after.association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
        assertThat(after.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(kit.merges.tracks).containsEntry(KARTING.id(), target.asMerge());
    }

    @Test
    @DisplayName("R89 — VENUE_MERGED: la sessió passa al recinte que es queda, amb el mateix traçat fixat, i es reprocessa")
    void venueMergeMovesFixedSessions() {
        setUp(TWO_TRACKS);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));

        VenueRef kept = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000009"), "Circuit fusionat");
        catalogState.clear();
        catalogState.put(kept.id(), new SiteVenue(kept, TWO_TRACKS.pin(), TWO_TRACKS.perimeter(), null, TWO_TRACKS.tracks()));
        log(CatalogChangeType.VENUE_MERGED, TWO_TRACKS.id(), null, null, new CatalogChange.Target(kept.id(), null, null));
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.association().venue()).isEqualTo(kept);
        assertThat(after.association().layout().id()).isEqualTo(NACIONAL);
        assertThat(after.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(kit.queue.jobs).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(id));
    }

    // ── Perímetre (R91) ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("END-93 (d) i (c) — perímetre nou: una sessió sense recinte que hi cau dins hi passa; una associació fixada no es toca però es reprocessa")
    void perimeterChangeAdoptsSessionsWithoutVenue() {
        setUp();
        SessionId orphan = SessionId.newId();
        record.record(upload(orphan, ROGER, null, null, null, null, null, MoiaFixture.session()));
        assertThat(sessions.store.get(orphan).association().status()).isEqualTo(AssociationStatus.NO_VENUE);
        catalogState.put(TWO_TRACKS.id(), TWO_TRACKS);
        SessionId fixed = SessionId.newId();
        record.record(upload(fixed, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));
        catalogState.remove(TWO_TRACKS.id());

        catalogState.put(MOIA.id(), MOIA);
        log(CatalogChangeType.PERIMETER_CHANGED, MOIA_REF.id(), null, null, null);
        consumer.consumeBatch();

        Session adopted = sessions.store.get(orphan);
        assertThat(adopted.association().venue()).isEqualTo(MOIA_REF);
        assertThat(adopted.association().track()).isEqualTo(CORRIOLS);
        assertThat(adopted.association().fixedLevel()).isEqualTo(FixedLevel.NONE);
        assertThat(kit.queue.jobs).extracting(job -> job.sessionId()).contains(orphan);
        assertThat(sessions.store.get(fixed).association().venue().id()).isEqualTo(TWO_TRACKS.id());
    }

    @Test
    @DisplayName("END-93 (e) — perímetre nou: una associació automàtica que hi queda fora perd el recinte i el pilot rep un avís")
    void perimeterChangeDropsAutomaticAssociationsOutside() {
        setUp(MOIA);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, null, null, null, null, null, MoiaFixture.session()));
        assertThat(sessions.store.get(id).association().venue()).isEqualTo(MOIA_REF);
        assertThat(sessions.store.get(id).association().fixedLevel()).isEqualTo(FixedLevel.NONE);

        catalogState.put(MOIA.id(), new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, FAR, null, MOIA.tracks()));
        log(CatalogChangeType.PERIMETER_CHANGED, MOIA_REF.id(), null, null, null);
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.association().status()).isEqualTo(AssociationStatus.NO_VENUE);
        assertThat(after.association().venue()).isNull();
        assertThat(kit.notices.ofType(NoticeType.VENUE_LOST)).singleElement()
            .satisfies(notice -> assertThat(notice.sessionIds()).containsExactly(id));
        assertThat(after.processingState()).isEqualTo(ProcessingState.PROCESSED);
    }

    // ── Cobertura de la verificació (2026-12-22) ────────────────────────────────────────

    /** Moià amb la porta donada, perímetre i paddock. */
    static SiteVenue moiaWithGate(com.ridei.sessions.domain.model.Gate line, boolean proposalsDisabled) {
        SiteGate gate = line == null ? null : new SiteGate(GATE.id(), line, GateStatus.VERIFIED);
        return new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK),
            List.of(new SiteTrack(CORRIOLS, null, gate, proposalsDisabled, List.of())));
    }

    private void processQueue(TrackId track) {
        SessionProcessingService worker = kit.processingService(kit.catalog);
        while (worker.processNext(track)) { }
    }

    @Test
    @DisplayName("END-12 — GATE_FLIPPED: les voltes que anaven al revés de la porta passen a ser del sentit de la porta, i la porta continua verificada")
    void gateFlippedChangesLapDirection() {
        com.ridei.sessions.domain.model.Gate northToSouth = com.ridei.sessions.domain.model.Gate.of(MoiaFixture.GATE_RIGHT, MoiaFixture.GATE_LEFT);
        setUp(moiaWithGate(northToSouth, false));
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        assertThat(sessions.store.get(id).timing().laps()).isNotEmpty()
            .allSatisfy(lap -> assertThat(lap.direction()).isEqualTo(com.ridei.sessions.domain.model.LapDirection.REVERSE));

        catalogState.put(MOIA.id(), MOIA);
        log(CatalogChangeType.GATE_FLIPPED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        consumer.consumeBatch();
        processQueue(CORRIOLS.id());

        Session after = sessions.store.get(id);
        assertThat(after.timing().laps()).hasSize(3).allSatisfy(lap -> {
            assertThat(lap.direction()).isEqualTo(com.ridei.sessions.domain.model.LapDirection.GATE);
            assertThat(lap.gateStatus()).isEqualTo(GateStatus.VERIFIED);
        });
    }

    @Test
    @DisplayName("END-53 — GATE_DELETED amb \"No proposar-ne cap més\": després la pista no té voltes i no es proposa cap porta")
    void gateDeletedWithProposalsDisabled() {
        setUp(MOIA);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        assertThat(sessions.store.get(id).timing().laps()).isNotEmpty();

        catalogState.put(MOIA.id(), moiaWithGate(null, true));
        log(CatalogChangeType.GATE_DELETED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        log(CatalogChangeType.GATE_PROPOSALS_CHANGED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        consumer.consumeBatch();
        processQueue(CORRIOLS.id());

        Session after = sessions.store.get(id);
        assertThat(after.timing().laps()).isEmpty();
        assertThat(new SessionDetail(after, false, true).gateProposal()).isNull();
        // La sessió següent tampoc no en té cap.
        Session next = record.record(atMoia(SessionId.newId(), MoiaFixture.session())).session();
        assertThat(new SessionDetail(next, false, true).gateProposal()).isNull();
        assertThat(next.timing().laps()).isEmpty();
    }

    @Test
    @DisplayName("END-54 — paddock reduït que deixa fora la furgoneta: la parada de 8:00 ja no és al paddock, el moviment no canvia i l'anada al paddock de 10:59 a 11:09 es manté")
    void paddockChangeOnMoia() {
        setUp(MOIA);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        Session before = sessions.store.get(id);
        com.ridei.sessions.domain.model.Stop vanStop = before.processing().stops().stream()
            .filter(st -> st.durationMillis() > 7 * 60_000).findFirst().orElseThrow();
        assertThat(vanStop.inPaddock()).isTrue();
        assertThat(before.processing().paddockTrips()).hasSize(1);

        List<com.ridei.sessions.domain.model.GeoPoint> smaller = List.of(at(50, -25), at(80, -25), at(80, 25), at(50, 25));
        catalogState.put(MOIA.id(), new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(smaller),
            MOIA.tracks()));
        log(CatalogChangeType.PADDOCK_CHANGED, MOIA_REF.id(), null, null, null);
        consumer.consumeBatch();
        processQueue(CORRIOLS.id());

        Session after = sessions.store.get(id);
        com.ridei.sessions.domain.model.Stop sameStop = after.processing().stops().stream()
            .filter(st -> st.durationMillis() > 7 * 60_000).findFirst().orElseThrow();
        assertThat(sameStop.inPaddock()).isFalse();
        assertThat(after.processing().metrics().movingMillis()).isEqualTo(before.processing().metrics().movingMillis());
        assertThat(after.processing().paddockTrips()).singleElement().satisfies(trip -> {
            assertThat(trip.startedAt()).isBetween(MoiaFixture.at("10:58:30"), MoiaFixture.at("10:59:30"));
            assertThat(trip.startedAt().plusMillis(trip.durationMillis()))
                .isBetween(MoiaFixture.at("11:08:30"), MoiaFixture.at("11:09:30"));
        });
    }

    @Test
    @DisplayName("END-93 (a) — perímetre nou en un circuit tancat amb voltes: la sessió fixada es marca fora del recinte i les voltes no canvien")
    void perimeterChangeMarksOutsideAndKeepsLaps() {
        TrackId speedTrack = TrackId.of("20000000-0000-4000-8000-0000000000a1");
        LayoutId loop = LayoutId.of("30000000-0000-4000-8000-0000000000a1");
        VenueRef r1 = new VenueRef(VenueId.of("10000000-0000-4000-8000-0000000000a1"), "R1");
        com.ridei.sessions.domain.model.TrackRef ref = new com.ridei.sessions.domain.model.TrackRef(speedTrack, "Velocitat", "ROAD_RACING",
            com.ridei.sessions.domain.model.TrackType.CLOSED_CIRCUIT);
        List<SiteTrack> tracks = List.of(new SiteTrack(ref, null, null, false,
            List.of(new SiteLayout(loop, "Bucle", true, MoiaFixture.loopGeometry()))));
        setUp(new SiteVenue(r1, MoiaFixture.ORIGIN, null, null, tracks));
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, r1.id(), speedTrack, loop, FixedLevel.LAYOUT, null, MoiaFixture.session()));
        Session before = sessions.store.get(id);
        assertThat(before.timing().validLaps()).isNotEmpty();
        assertThat(before.processing().outsideVenue()).isFalse();

        // Perímetre que només cobreix la meitat est de la xarxa: gran part del moviment en queda fora.
        Polygon half = Polygon.of(List.of(at(-600, -2300), at(300, -2300), at(300, 3000), at(-600, 3000)));
        catalogState.put(r1.id(), new SiteVenue(r1, MoiaFixture.ORIGIN, half, null, tracks));
        log(CatalogChangeType.PERIMETER_CHANGED, r1.id(), null, null, null);
        consumer.consumeBatch();
        processQueue(speedTrack);

        Session after = sessions.store.get(id);
        assertThat(after.processing().outsideVenue()).isTrue();
        assertThat(after.association().layout().id()).isEqualTo(loop);
        assertThat(after.timing().laps()).isEqualTo(before.timing().laps());
    }

    @Test
    @DisplayName("END-93 (b) — una sessió associada automàticament a R2 que queda dins del perímetre nou de R1 hi passa, pendent de triar traçat")
    void perimeterChangeMovesAutomaticAssociationToR1() {
        TrackId r1Track = TrackId.of("20000000-0000-4000-8000-0000000000b1");
        TrackId r2Track = TrackId.of("20000000-0000-4000-8000-0000000000b2");
        VenueRef r1 = new VenueRef(VenueId.of("10000000-0000-4000-8000-0000000000b1"), "R1");
        VenueRef r2 = new VenueRef(VenueId.of("10000000-0000-4000-8000-0000000000b2"), "R2");
        List<SiteLayout> layouts1 = List.of(new SiteLayout(LayoutId.of("30000000-0000-4000-8000-0000000000b1"), "GP", true, null),
            new SiteLayout(LayoutId.of("30000000-0000-4000-8000-0000000000b3"), "Nacional", false, null));
        List<SiteLayout> layouts2 = List.of(new SiteLayout(LayoutId.of("30000000-0000-4000-8000-0000000000b2"), "Únic", true, null),
            new SiteLayout(LayoutId.of("30000000-0000-4000-8000-0000000000b4"), "Curt", false, null));
        SiteTrack t1 = new SiteTrack(new com.ridei.sessions.domain.model.TrackRef(r1Track, "Velocitat 1", "ROAD_RACING",
            com.ridei.sessions.domain.model.TrackType.CLOSED_CIRCUIT), null, null, false, layouts1);
        SiteTrack t2 = new SiteTrack(new com.ridei.sessions.domain.model.TrackRef(r2Track, "Velocitat 2", "ROAD_RACING",
            com.ridei.sessions.domain.model.TrackType.CLOSED_CIRCUIT), null, null, false, layouts2);
        // R2 té el pin a la xarxa (la sessió hi queda a prop); R1, a 1,5 km.
        SiteVenue r2Venue = new SiteVenue(r2, at(-600, 0), null, null, List.of(t2));
        SiteVenue r1Venue = new SiteVenue(r1, at(-600, 1500), null, null, List.of(t1));
        setUp(r1Venue, r2Venue);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, null, null, null, null, null, MoiaFixture.session()));
        Session before = sessions.store.get(id);
        assertThat(before.association().venue()).isEqualTo(r2);
        assertThat(before.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(before.association().fixedLevel()).isEqualTo(FixedLevel.NONE);

        catalogState.put(r1.id(), new SiteVenue(r1, r1Venue.pin(), Polygon.of(MoiaFixture.PERIMETER), null, List.of(t1)));
        log(CatalogChangeType.PERIMETER_CHANGED, r1.id(), null, null, null);
        consumer.consumeBatch();

        Session after = sessions.store.get(id);
        assertThat(after.association().venue()).isEqualTo(r1);
        assertThat(after.association().track().id()).isEqualTo(r1Track);
        assertThat(after.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(after.association().layout()).isNull();
    }

    @Test
    @DisplayName("END-92 — després d'un reprocessament automàtic (R13), una sessió corregida a \"No és de cap recinte\" continua sense recinte, encara que caigui dins d'un perímetre")
    void noVenueSurvivesReprocessing() {
        setUp(MOIA);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        kit.changeAssociationService().change(new ChangeAssociationCommand(ROGER, id, null, null, null, true));
        long hours = kit.engineHours.store.get(id).millis();

        log(CatalogChangeType.PERIMETER_CHANGED, MOIA_REF.id(), null, null, null);
        log(CatalogChangeType.GATE_MOVED, MOIA_REF.id(), CORRIOLS.id(), null, null);
        consumer.consumeBatch();
        processQueue(CORRIOLS.id());

        Session after = sessions.store.get(id);
        assertThat(after.association().status()).isEqualTo(AssociationStatus.NO_VENUE);
        assertThat(after.association().fixedLevel()).isEqualTo(FixedLevel.VENUE);
        assertThat(kit.engineHours.store.get(id).millis()).isEqualTo(hours);
    }

    @Test
    @DisplayName("END-92 — corregida a la pista Y, quan l'administrador mou la porta de Y la sessió passa per la cua, continua a Y fixada i té les voltes recalculades")
    void correctedSessionFollowsGateMoveOnTheNewTrack() {
        com.ridei.sessions.domain.model.TrackRef extrem = new com.ridei.sessions.domain.model.TrackRef(
            TrackId.of("20000000-0000-4000-8000-0000000000c5"), "Extrem", "ENDURO", com.ridei.sessions.domain.model.TrackType.TRAIL_NETWORK);
        java.util.function.Function<SiteGate, SiteVenue> venueWith = gate -> new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN,
            Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK), List.of(
                new SiteTrack(CORRIOLS, null, null, false, List.of()),
                new SiteTrack(extrem, null, gate, false, List.of())));
        setUp(venueWith.apply(GATE));
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        assertThat(sessions.store.get(id).association().track()).isEqualTo(CORRIOLS);
        Session corrected = kit.changeAssociationService().change(new ChangeAssociationCommand(ROGER, id, MOIA_REF.id(), extrem.id(), null, false));
        assertThat(corrected.timing().laps()).hasSize(3);
        List<java.time.Instant> starts = corrected.timing().laps().stream().map(Lap::startedAt).toList();

        // La porta de Y es mou 1 km cap al nord, sobre T1.
        SiteGate moved = new SiteGate(GATE.id(), com.ridei.sessions.domain.model.Gate.of(at(-6, 1000), at(6, 1000)), GateStatus.VERIFIED);
        catalogState.put(MOIA_REF.id(), venueWith.apply(moved));
        log(CatalogChangeType.GATE_MOVED, MOIA_REF.id(), extrem.id(), null, null);
        consumer.consumeBatch();
        assertThat(kit.queue.jobs).extracting(job -> job.sessionId()).containsExactly(id);
        processQueue(extrem.id());

        Session after = sessions.store.get(id);
        assertThat(after.processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(after.association().track()).isEqualTo(extrem);
        assertThat(after.association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
        // A 1 km la porta només es creua un cop per volta (3 creuaments, sense la sortida ni el refredament): 2 voltes.
        assertThat(after.timing().laps()).hasSize(2);
        assertThat(after.timing().laps().stream().map(Lap::startedAt).toList()).doesNotContainAnyElementsOf(starts);
    }

    private void log(CatalogChangeType type, VenueId venue, TrackId track, LayoutId layout, CatalogChange.Target target) {
        kit.changes.log.add(new CatalogChange(++seq, type, venue, track, layout, target, NOW));
    }

    private static com.ridei.sessions.domain.model.GeoPoint at(double x, double y) {
        return MoiaFixture.PLANE.toGeo(new Vector(x, y));
    }
}
