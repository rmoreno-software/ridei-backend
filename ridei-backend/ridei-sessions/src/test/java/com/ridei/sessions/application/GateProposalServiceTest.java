package com.ridei.sessions.application;

import static com.ridei.sessions.application.CatalogChangesConsumerTest.MOIA_NO_GATE;
import static com.ridei.sessions.application.RecordSessionEnduroTest.CORRIOLS;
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
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.exception.GateAlreadyExistsException;
import com.ridei.sessions.domain.exception.NoGateProposalException;
import com.ridei.sessions.domain.exception.NotATrailNetworkException;
import com.ridei.sessions.domain.exception.SessionNotFoundException;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.port.out.GaragePort;
import com.ridei.sessions.domain.service.GateDiscardPolicy;

class GateProposalServiceTest {

    static final RiderId ANNA = RiderId.of("00000000-0000-4000-8000-0000000000a2");
    static final RiderId PAU = RiderId.of("00000000-0000-4000-8000-0000000000a3");

    InMemorySessions sessions;
    ProcessingTestKit kit;
    RecordSessionService record;
    GateProposalService proposals;

    void setUp(SiteVenue... venues) {
        sessions = new InMemorySessions();
        kit = new ProcessingTestKit(sessions, new InMemoryTelemetry(), ProcessingTestKit.FakeSiteCatalog.of(venues),
            Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        proposals = kit.gateProposalService();
    }

    @BeforeEach
    void moia() {
        setUp(MOIA_NO_GATE);
    }

    private SessionId recorded(RiderId rider) {
        SessionId id = SessionId.newId();
        record.record(upload(id, rider, MOIA_REF.id(), CORRIOLS.id(), null, null, null, MoiaFixture.session()));
        assertThat(sessions.store.get(id).processing().gateProposal()).isNotNull();
        return id;
    }

    @Test
    @DisplayName("END-11 i R8 — confirmar crea la porta amb la línia proposada i encua totes les sessions de la pista")
    void confirmCreatesTheGateAndReprocessesTheTrack() {
        SessionId first = recorded(ROGER);
        SessionId second = recorded(ROGER);
        GateProposal proposal = sessions.store.get(first).processing().gateProposal();

        Session result = proposals.confirm(ROGER, first, null);

        assertThat(kit.gateWriter.created).containsEntry(CORRIOLS.id(), Gate.of(proposal.left(), proposal.right()));
        assertThat(result.processingState()).isEqualTo(ProcessingState.REPROCESSING);
        assertThat(sessions.store.get(second).processingState()).isEqualTo(ProcessingState.REPROCESSING);
        assertThat(kit.queue.jobs).extracting(job -> job.sessionId()).containsExactlyInAnyOrder(first, second);
    }

    @Test
    @DisplayName("END-11 — confirmar amb la línia moguda pel pilot crea la porta amb aquesta línia, tal com arriba")
    void confirmWithAMovedLine() {
        SessionId id = recorded(ROGER);
        Gate moved = Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT);

        proposals.confirm(ROGER, id, moved);

        assertThat(kit.gateWriter.created).containsEntry(CORRIOLS.id(), moved);
    }

    @Test
    @DisplayName("END-45 i R6 — si la pista ja té porta, 409 GATE_ALREADY_EXISTS i no se'n crea cap altra")
    void secondConfirmationConflicts() {
        SessionId mine = recorded(ROGER);
        SessionId other = recorded(ANNA);
        proposals.confirm(ROGER, mine, null);

        assertThatThrownBy(() -> proposals.confirm(ANNA, other, null)).isInstanceOf(GateAlreadyExistsException.class);
        assertThat(kit.gateWriter.created).hasSize(1);
    }

    @Test
    @DisplayName("C§1.9 i END-46 — sense proposta, 409 NO_GATE_PROPOSAL; fora d'una TRAIL_NETWORK, 422 NOT_A_TRAIL_NETWORK; d'un altre pilot, 404")
    void rejections() {
        setUp(MOIA);
        SessionId withGate = SessionId.newId();
        record.record(atMoia(withGate, MoiaFixture.session()));
        assertThatThrownBy(() -> proposals.confirm(ROGER, withGate, null)).isInstanceOf(NoGateProposalException.class);
        assertThatThrownBy(() -> proposals.discard(ROGER, withGate, GateDiscardReason.NOT_NOW)).isInstanceOf(NoGateProposalException.class);
        assertThatThrownBy(() -> proposals.confirm(ANNA, withGate, null)).isInstanceOf(SessionNotFoundException.class);

        setUp(TWO_TRACKS);
        SessionId circuit = SessionId.newId();
        record.record(upload(circuit, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));
        assertThatThrownBy(() -> proposals.confirm(ROGER, circuit, null)).isInstanceOf(NotATrailNetworkException.class);
        assertThat(kit.gateWriter.created).isEmpty();
    }

    @Test
    @DisplayName("END-52 b — descartar amb NOT_NOW es desa un cop (idempotent) i no compta per a tothom")
    void discardNotNowIsIdempotent() {
        SessionId id = recorded(ROGER);

        proposals.discard(ROGER, id, GateDiscardReason.NOT_NOW);
        Session result = proposals.discard(ROGER, id, GateDiscardReason.NOT_NOW);

        assertThat(result.id()).isEqualTo(id);
        assertThat(kit.gates.discards).singleElement().satisfies(discard -> {
            assertThat(discard.riderId()).isEqualTo(ROGER);
            assertThat(discard.reason()).isEqualTo(GateDiscardReason.NOT_NOW);
            assertThat(discard.discardedAt()).isEqualTo(NOW);
        });
        assertThat(GateDiscardPolicy.discardedForEveryone(kit.gates.discards, ProcessingTestKit.SETTINGS)).isEmpty();
        assertThat(kit.queue.jobs).isEmpty();
    }

    @Test
    @DisplayName("END-52 c i d — dos pilots amb NOT_THE_START la treuen a tothom; el pilot la pot recuperar i confirmar igualment")
    void twoRidersDiscardForEveryoneAndTheProposalCanStillBeConfirmed() {
        SessionId mine = recorded(ROGER);
        SessionId other = recorded(PAU);

        proposals.discard(ROGER, mine, GateDiscardReason.NOT_THE_START);
        proposals.discard(PAU, other, GateDiscardReason.NOT_THE_START);
        assertThat(GateDiscardPolicy.discardedForEveryone(kit.gates.discards, ProcessingTestKit.SETTINGS)).isNotEmpty();

        proposals.confirm(ROGER, mine, null);
        assertThat(kit.gateWriter.created).containsKey(CORRIOLS.id());
    }

    @Test
    @DisplayName("END-74 — dues pistes TRAIL_NETWORK al mateix recinte, cadascuna amb la seva àrea: cada sessió va sola a la seva pista i cada pista té la seva porta")
    void eachTrackHasItsOwnGate() {
        com.ridei.sessions.domain.model.TrackRef iniciacio = new com.ridei.sessions.domain.model.TrackRef(
            com.ridei.sessions.domain.model.TrackId.of("20000000-0000-4000-8000-0000000000f1"), "Iniciació", "ENDURO",
            com.ridei.sessions.domain.model.TrackType.TRAIL_NETWORK);
        com.ridei.sessions.domain.model.TrackRef extrem = new com.ridei.sessions.domain.model.TrackRef(
            com.ridei.sessions.domain.model.TrackId.of("20000000-0000-4000-8000-0000000000f2"), "Extrem", "ENDURO",
            com.ridei.sessions.domain.model.TrackType.TRAIL_NETWORK);
        com.ridei.sessions.domain.model.Polygon farArea = com.ridei.sessions.domain.model.Polygon.of(java.util.List.of(
            MoiaFixture.at(5000, -100), MoiaFixture.at(5200, -100), MoiaFixture.at(5200, 100), MoiaFixture.at(5000, 100)));
        SiteVenue.SiteGate extremGate = new SiteVenue.SiteGate(java.util.UUID.fromString("30000000-0000-4000-8000-0000000000f2"),
            Gate.of(MoiaFixture.at(5100, -6), MoiaFixture.at(5100, 6)), com.ridei.sessions.domain.model.GateStatus.VERIFIED);
        setUp(new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, MOIA.perimeter(), MOIA.paddock(), java.util.List.of(
            new SiteVenue.SiteTrack(iniciacio, com.ridei.sessions.domain.model.Polygon.of(MoiaFixture.PERIMETER), null, false, java.util.List.of()),
            new SiteVenue.SiteTrack(extrem, farArea, extremGate, false, java.util.List.of()))));

        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, MOIA_REF.id(), null, null, null, null, MoiaFixture.session()));
        Session session = sessions.store.get(id);
        assertThat(session.association().track()).isEqualTo(iniciacio);
        // La porta d'Extrem no és la d'Iniciació: la sessió no té voltes i rep una proposta per a la seva pista.
        assertThat(session.timing().laps()).isEmpty();
        assertThat(session.processing().gateProposal()).isNotNull();

        proposals.confirm(ROGER, id, null);

        assertThat(kit.gateWriter.created).containsOnlyKeys(iniciacio.id());
    }
}
