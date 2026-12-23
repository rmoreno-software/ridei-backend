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

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.port.out.GaragePort;

/** C§1.8: {@code gateProposal.discardedByMe} i {@code gateMarking} es calculen en llegir, sense cridar circuits (D11). */
class SessionDetailGateTest {

    static final RiderId ANNA = RiderId.of("00000000-0000-4000-8000-0000000000a2");
    static final SiteVenue MOIA_DISABLED = new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER),
        Polygon.of(MoiaFixture.PADDOCK), List.of(new SiteTrack(CORRIOLS, null, null, true, List.of())));

    InMemorySessions sessions;
    ProcessingTestKit kit;
    RecordSessionService record;
    ListSessionsService detail;

    void setUp(SiteVenue venue) {
        sessions = new InMemorySessions();
        InMemoryTelemetry telemetry = new InMemoryTelemetry();
        kit = new ProcessingTestKit(sessions, telemetry, ProcessingTestKit.FakeSiteCatalog.of(venue), Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        detail = new ListSessionsService(sessions, telemetry, kit.gates);
    }

    private SessionId recorded(RiderId rider) {
        SessionId id = SessionId.newId();
        record.record(upload(id, rider, MOIA_REF.id(), CORRIOLS.id(), null, null, null, MoiaFixture.session()));
        return id;
    }

    @Test
    @DisplayName("END-10 i R58 — la proposta surt al detall; després de descartar-la, amb discardedByMe només per a qui l'ha descartat")
    void discardedByMeIsPerRider() {
        setUp(MOIA_NO_GATE);
        SessionId mine = recorded(ROGER);
        SessionId hers = recorded(ANNA);
        assertThat(detail.get(ROGER, mine).proposalDiscardedByMe()).isFalse();

        kit.gateProposalService().discard(ROGER, mine, GateDiscardReason.NOT_NOW);

        SessionDetail after = detail.get(ROGER, mine);
        assertThat(after.session().processing().gateProposal()).isNotNull();
        assertThat(after.proposalDiscardedByMe()).isTrue();
        assertThat(detail.get(ANNA, hers).proposalDiscardedByMe()).isFalse();
    }

    @Test
    @DisplayName("END-87 a i R58 — gateMarking: permès sense porta, TRACK_HAS_GATE amb porta i PROPOSALS_DISABLED amb les propostes desactivades")
    void gateMarking() {
        setUp(MOIA_NO_GATE);
        assertThat(detail.get(ROGER, recorded(ROGER)).gateMarking())
            .isEqualTo(new SessionDetail.GateMarking(true, null));

        setUp(MOIA);
        SessionId withGate = SessionId.newId();
        record.record(atMoia(withGate, MoiaFixture.session()));
        assertThat(detail.get(ROGER, withGate).gateMarking())
            .isEqualTo(new SessionDetail.GateMarking(false, SessionDetail.GateMarkingReason.TRACK_HAS_GATE));

        setUp(MOIA_DISABLED);
        SessionDetail disabled = detail.get(ROGER, recorded(ROGER));
        assertThat(disabled.gateMarking())
            .isEqualTo(new SessionDetail.GateMarking(false, SessionDetail.GateMarkingReason.PROPOSALS_DISABLED));
        assertThat(disabled.gateProposal()).isNull();
    }

    @Test
    @DisplayName("C§1.8 — gateMarking és null si la sessió no és d'una pista TRAIL_NETWORK")
    void noGateMarkingOutsideANetwork() {
        setUp(TWO_TRACKS);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));

        assertThat(detail.get(ROGER, id).gateMarking()).isNull();
    }
}
