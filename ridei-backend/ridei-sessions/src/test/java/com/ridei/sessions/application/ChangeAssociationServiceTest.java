package com.ridei.sessions.application;

import static com.ridei.sessions.application.RecordSessionEnduroTest.CORRIOLS;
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
import static com.ridei.sessions.application.RecordSessionEnduroTest.sevenHours;
import static com.ridei.sessions.application.RecordSessionEnduroTest.upload;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.exception.CatalogMismatchException;
import com.ridei.sessions.domain.exception.LayoutRequiredException;
import com.ridei.sessions.domain.exception.SessionHasNoSamplesException;
import com.ridei.sessions.domain.exception.SessionNotFoundException;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.ContinuationIds;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.GaragePort;

class ChangeAssociationServiceTest {

    final Map<VenueId, SiteVenue> catalogState = new LinkedHashMap<>();
    InMemorySessions sessions;
    InMemoryTelemetry telemetry;
    ProcessingTestKit kit;
    RecordSessionService record;
    ChangeAssociationService associations;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessions();
        telemetry = new InMemoryTelemetry();
        kit = new ProcessingTestKit(sessions, telemetry, new ProcessingTestKit.FakeSiteCatalog(catalogState::values),
            Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        associations = kit.changeAssociationService();
    }

    private void catalog(SiteVenue... venues) {
        catalogState.clear();
        for (SiteVenue venue : venues) catalogState.put(venue.id(), venue);
    }

    private static ChangeAssociationCommand to(SessionId id, VenueId venue, TrackId track, LayoutId layout) {
        return new ChangeAssociationCommand(ROGER, id, venue, track, layout, false);
    }

    private SessionId withoutVenue() {
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, null, null, null, null, null, MoiaFixture.session()));
        assertThat(sessions.store.get(id).association().status()).isEqualTo(AssociationStatus.NO_VENUE);
        return id;
    }

    @Test
    @DisplayName("END-17 i R89 — associar una sessió sense recinte a una TRAIL_NETWORK amb porta: voltes, fixada a pista i una sola aportació d'hores")
    void associateASessionWithoutVenue() {
        SessionId id = withoutVenue();
        assertThat(sessions.store.get(id).timing().laps()).isEmpty();
        catalog(MOIA);

        Session result = associations.change(to(id, MOIA_REF.id(), CORRIOLS.id(), null));

        assertThat(result.association().venue()).isEqualTo(MOIA_REF);
        assertThat(result.association().track()).isEqualTo(CORRIOLS);
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
        assertThat(result.association().status()).isEqualTo(AssociationStatus.ASSOCIATED);
        assertThat(result.processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(result.timing().laps()).isNotEmpty();
        assertThat(kit.engineHours.store).containsOnlyKeys(id);
        assertThat(result.updatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("END-91 b — triar el traçat d'un circuit tancat el fixa (LAYOUT); un traçat sense meta deixa la sessió sense voltes")
    void chooseTheLayout() {
        catalog(TWO_TRACKS);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), MX.id(), null, FixedLevel.TRACK, null, MoiaFixture.session()));
        assertThat(sessions.store.get(id).association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);

        Session result = associations.change(to(id, TWO_TRACKS.id(), MX.id(), NACIONAL));

        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(result.association().layout().id()).isEqualTo(NACIONAL);
        assertThat(result.association().status()).isEqualTo(AssociationStatus.ASSOCIATED);
        assertThat(result.timing().laps()).isEmpty();
    }

    @Test
    @DisplayName("R92 — en un circuit tancat sense traçats, el traçat ha de faltar: queda pendent de traçat i fixada a pista")
    void closedCircuitWithoutLayouts() {
        catalog(TWO_TRACKS);
        SessionId id = withoutVenueAt(TWO_TRACKS);

        Session result = associations.change(to(id, TWO_TRACKS.id(), KARTING.id(), null));

        assertThat(result.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT);
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
        assertThatThrownBy(() -> associations.change(to(id, TWO_TRACKS.id(), KARTING.id(), NACIONAL)))
            .isInstanceOf(CatalogMismatchException.class);
    }

    @Test
    @DisplayName("C§1.10 — CATALOG_MISMATCH (recinte, pista o traçat que no hi són, o traçat en una TRAIL_NETWORK) i LAYOUT_REQUIRED")
    void validatesAgainstTheCatalog() {
        catalog(MOIA, TWO_TRACKS);
        SessionId id = withoutVenueAt(MOIA);

        assertThatThrownBy(() -> associations.change(to(id, VenueId.of("10000000-0000-4000-8000-0000000000ff"), CORRIOLS.id(), null)))
            .isInstanceOf(CatalogMismatchException.class);
        assertThatThrownBy(() -> associations.change(to(id, MOIA_REF.id(), MX.id(), null))).isInstanceOf(CatalogMismatchException.class);
        assertThatThrownBy(() -> associations.change(to(id, MOIA_REF.id(), CORRIOLS.id(), NACIONAL)))
            .isInstanceOf(CatalogMismatchException.class);
        assertThatThrownBy(() -> associations.change(to(id, TWO_TRACKS.id(), MX.id(), LayoutId.of("30000000-0000-4000-8000-0000000000ff"))))
            .isInstanceOf(CatalogMismatchException.class);
        assertThatThrownBy(() -> associations.change(to(id, TWO_TRACKS.id(), MX.id(), null))).isInstanceOf(LayoutRequiredException.class);
        assertThatThrownBy(() -> new ChangeAssociationCommand(ROGER, id, MOIA_REF.id(), null, null, true))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ChangeAssociationCommand(ROGER, id, MOIA_REF.id(), null, null, false))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("END-92 i END-46 — \"No és de cap recinte\" la fixa sense recinte (el reprocessament posterior, a CatalogChangesConsumerTest); d'un altre pilot, 404")
    void noVenue() {
        catalog(MOIA);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));

        Session result = associations.change(new ChangeAssociationCommand(ROGER, id, null, null, null, true));

        assertThat(result.association().status()).isEqualTo(AssociationStatus.NO_VENUE);
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.VENUE);
        assertThat(result.timing().laps()).isEmpty();
        assertThat(kit.engineHours.store).containsOnlyKeys(id);
        assertThatThrownBy(() -> associations.change(new ChangeAssociationCommand(RiderId.of("50000000-0000-4000-8000-0000000000ff"), id,
            null, null, null, true))).isInstanceOf(SessionNotFoundException.class);
    }

    @Test
    @DisplayName("END-92 i R67 — sessió sense traça: 422 SESSION_HAS_NO_SAMPLES i no canvia")
    void sessionWithoutTrace() {
        catalog(MOIA);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        telemetry.store.remove(id);

        assertThatThrownBy(() -> associations.change(new ChangeAssociationCommand(ROGER, id, null, null, null, true)))
            .isInstanceOf(SessionHasNoSamplesException.class);
        assertThat(sessions.store.get(id).association().venue()).isEqualTo(MOIA_REF);
    }

    @Test
    @DisplayName("END-92, R63 i R87 — la correcció s'aplica a totes les sessions de la continuació")
    void appliesToTheWholeContinuation() {
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, null, null, null, null, null, sevenHours()));
        SessionId next = ContinuationIds.of(id, 1);
        catalog(MOIA);

        associations.change(to(next, MOIA_REF.id(), CORRIOLS.id(), null));

        assertThat(sessions.store.get(id).association().track()).isEqualTo(CORRIOLS);
        assertThat(sessions.store.get(next).association().track()).isEqualTo(CORRIOLS);
        assertThat(sessions.store.get(id).association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
    }

    @Test
    @DisplayName("R87 i C§1.10 — corregir la pista reprocessa també la pista antiga; el mateix cos dues vegades no torna a reprocessar")
    void reprocessesTheOldTrackAndIsIdempotent() {
        catalog(MOIA);
        SessionId moved = SessionId.newId();
        SessionId stays = SessionId.newId();
        record.record(atMoia(moved, MoiaFixture.session()));
        record.record(atMoia(stays, MoiaFixture.session()));
        catalog(MOIA, TWO_TRACKS);

        associations.change(to(moved, TWO_TRACKS.id(), MX.id(), NACIONAL));

        assertThat(sessions.store.get(stays).processingState()).isEqualTo(ProcessingState.REPROCESSING);
        assertThat(kit.queue.jobs).extracting(job -> job.sessionId()).contains(stays);
        int jobs = kit.queue.jobs.size();
        Session before = sessions.store.get(moved);

        Session again = associations.change(to(moved, TWO_TRACKS.id(), MX.id(), NACIONAL));

        assertThat(kit.queue.jobs).hasSize(jobs);
        assertThat(again.association()).isEqualTo(before.association());
        assertThat(again.processingState()).isEqualTo(before.processingState());
    }

    // ── Cobertura de la verificació (2026-12-22) ────────────────────────────────────────

    static final com.ridei.sessions.domain.model.TrackRef SPEED = new com.ridei.sessions.domain.model.TrackRef(
        TrackId.of("20000000-0000-4000-8000-0000000000c1"), "Velocitat", "ROAD_RACING",
        com.ridei.sessions.domain.model.TrackType.CLOSED_CIRCUIT);
    static final LayoutId GP = LayoutId.of("30000000-0000-4000-8000-0000000000c1");
    static final LayoutId NACIONAL_LOOP = LayoutId.of("30000000-0000-4000-8000-0000000000c2");
    static final com.ridei.sessions.domain.model.VenueRef CIRCUIT_REF = new com.ridei.sessions.domain.model.VenueRef(
        VenueId.of("10000000-0000-4000-8000-0000000000c1"), "Circuit");

    /** Circuit tancat damunt de Moià: el GP (per defecte) té la meta lluny de la traça; el Nacional, a la porta. */
    static SiteVenue circuit(SiteVenue.SiteLayout... extra) {
        com.ridei.sessions.domain.model.Gate farLine = com.ridei.sessions.domain.model.Gate.of(MoiaFixture.at(4000, 0), MoiaFixture.at(4012, 0));
        java.util.List<com.ridei.sessions.domain.model.GeoPoint> farPath = java.util.List.of(
            MoiaFixture.at(4000, 0), MoiaFixture.at(4000, 2000), MoiaFixture.at(3000, 2000), MoiaFixture.at(3000, 0));
        java.util.List<SiteVenue.SiteLayout> layouts = new java.util.ArrayList<>(java.util.List.of(
            new SiteVenue.SiteLayout(GP, "GP", true, com.ridei.sessions.domain.model.TrackGeometry.of(farLine, farPath)),
            new SiteVenue.SiteLayout(NACIONAL_LOOP, "Nacional", false, MoiaFixture.loopGeometry())));
        layouts.addAll(java.util.List.of(extra));
        return new SiteVenue(CIRCUIT_REF, MoiaFixture.ORIGIN, null, null,
            java.util.List.of(new SiteVenue.SiteTrack(SPEED, null, null, false, layouts)));
    }

    @Test
    @DisplayName("END-91 (a) — sense recinte, el backend l'associa a la pista d'un circuit tancat (R13): pendent de triar traçat, sense voltes, amb un avís i hores; el traçat no s'assigna sol")
    void backendAssociatesToAClosedCircuit() {
        catalog(circuit());
        SessionId id = SessionId.newId();

        Session session = record.record(upload(id, ROGER, null, null, null, null, null, MoiaFixture.session())).session();

        assertThat(session.association().venue()).isEqualTo(CIRCUIT_REF);
        assertThat(session.association().track()).isEqualTo(SPEED);
        assertThat(session.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(session.association().layout()).isNull();
        assertThat(session.timing().laps()).isEmpty();
        assertThat(kit.notices.store.values()).singleElement().satisfies(n -> assertThat(n.sessionIds()).containsExactly(id));
        assertThat(kit.engineHours.store).containsKey(id);
    }

    @Test
    @DisplayName("END-91 — quan el pilot tria el Nacional, la sessió en té les voltes, calculades com ara, i el traçat queda fixat; les hores no es dupliquen")
    void choosingTheNacionalGivesItsLaps() {
        catalog(circuit());
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, null, null, null, null, null, MoiaFixture.session()));
        long hours = kit.engineHours.store.get(id).millis();

        Session result = associations.change(to(id, CIRCUIT_REF.id(), SPEED.id(), NACIONAL_LOOP));

        assertThat(result.association().layout().id()).isEqualTo(NACIONAL_LOOP);
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(result.timingModel()).isEqualTo(com.ridei.sessions.domain.model.TimingModel.LAYOUT);
        assertThat(result.timing().laps()).isNotEmpty();
        assertThat(result.timing().validLaps()).isNotEmpty();
        assertThat(kit.engineHours.store).containsOnlyKeys(id);
        assertThat(kit.engineHours.store.get(id).millis()).isEqualTo(hours);
    }

    @Test
    @DisplayName("END-98 — va triar el GP però va rodar el Nacional: corregir només el traçat recalcula les voltes amb la meta del Nacional i el fixa; un traçat nou no el canvia")
    void correctOnlyTheLayout() {
        catalog(circuit());
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, CIRCUIT_REF.id(), SPEED.id(), GP, FixedLevel.LAYOUT, null, MoiaFixture.session()));
        assertThat(sessions.store.get(id).timing().laps()).isEmpty();

        Session result = associations.change(to(id, CIRCUIT_REF.id(), SPEED.id(), NACIONAL_LOOP));

        assertThat(result.association().layout().id()).isEqualTo(NACIONAL_LOOP);
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(result.timing().laps()).isNotEmpty();

        LayoutId newLayout = LayoutId.of("30000000-0000-4000-8000-0000000000c9");
        catalog(circuit(new SiteVenue.SiteLayout(newLayout, "Nou", false, null)));
        CatalogChangesConsumer consumer = kit.consumer();
        kit.changes.log.add(new com.ridei.sessions.domain.model.CatalogChange(1, com.ridei.sessions.domain.model.CatalogChangeType.LAYOUT_CREATED,
            CIRCUIT_REF.id(), SPEED.id(), newLayout, null, NOW));
        consumer.consumeBatch();
        assertThat(sessions.store.get(id).association().layout().id()).isEqualTo(NACIONAL_LOOP);
        assertThat(sessions.store.get(id).timing().laps()).isEqualTo(result.timing().laps());
    }

    @Test
    @DisplayName("END-50 — sense recinte, una moto d'asfalt es processa amb el perfil circuit; en associar-la a una TRAIL_NETWORK es reprocessa amb el perfil off-road")
    void asphaltSessionIsReprocessedOffRoad() {
        com.ridei.sessions.domain.model.MotorbikeSnapshot r6 = new com.ridei.sessions.domain.model.MotorbikeSnapshot(
            com.ridei.sessions.domain.model.MotorbikeId.of("40000000-0000-4000-8000-0000000000c1"), "R6", "SUPERSPORT", "ASPHALT");
        RecordSessionService recordR6 = kit.recordService(bike -> bike.equals(r6.motorbikeId()) ? Optional.of(r6) : Optional.empty());
        SessionId id = SessionId.newId();
        recordR6.record(new RecordSessionCommand(id, ROGER, null, null, null, null, r6.motorbikeId(), null, null, null, null, null,
            null, java.util.List.of(), MoiaFixture.session()));
        assertThat(sessions.store.get(id).processing().profile()).isEqualTo(com.ridei.sessions.domain.model.ProcessingProfile.CIRCUIT);
        catalog(MOIA);

        Session result = associations.change(to(id, MOIA_REF.id(), CORRIOLS.id(), null));

        assertThat(result.processing().profile()).isEqualTo(com.ridei.sessions.domain.model.ProcessingProfile.OFF_ROAD);
        assertThat(result.processingState()).isEqualTo(ProcessingState.PROCESSED);
    }

    @Test
    @DisplayName("END-92 — corregir de la pista X a la pista Y: la sessió té les voltes de Y i les hores de motor no canvien")
    void correctingTheTrackKeepsTheHours() {
        com.ridei.sessions.domain.model.TrackRef other = new com.ridei.sessions.domain.model.TrackRef(
            TrackId.of("20000000-0000-4000-8000-0000000000c5"), "Extrem", "ENDURO", com.ridei.sessions.domain.model.TrackType.TRAIL_NETWORK);
        SiteVenue twoNetworks = new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, MOIA.perimeter(), MOIA.paddock(), java.util.List.of(
            new SiteVenue.SiteTrack(CORRIOLS, null, null, false, java.util.List.of()),
            new SiteVenue.SiteTrack(other, null, RecordSessionEnduroTest.GATE, false, java.util.List.of())));
        catalog(twoNetworks);
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        assertThat(sessions.store.get(id).timing().laps()).isEmpty();
        long hours = kit.engineHours.store.get(id).millis();

        Session result = associations.change(to(id, MOIA_REF.id(), other.id(), null));

        assertThat(result.association().track()).isEqualTo(other);
        assertThat(result.timing().laps()).hasSize(3);
        assertThat(kit.engineHours.store).containsOnlyKeys(id);
        assertThat(kit.engineHours.store.get(id).millis()).isEqualTo(hours);
    }

    /** Sessió sense recinte quan el catàleg encara no té el recinte, que després ja hi és. */
    private SessionId withoutVenueAt(SiteVenue venue) {
        Map<VenueId, SiteVenue> saved = new LinkedHashMap<>(catalogState);
        catalogState.clear();
        SessionId id = withoutVenue();
        catalogState.putAll(saved);
        assertThat(catalogState).containsKey(venue.id());
        return id;
    }
}
