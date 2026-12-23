package com.ridei.sessions.application;

import static com.ridei.sessions.application.CatalogChangesConsumerTest.MOIA_NO_GATE;
import static com.ridei.sessions.application.RecordSessionEnduroTest.CORRIOLS;
import static com.ridei.sessions.application.RecordSessionEnduroTest.GATE;
import static com.ridei.sessions.application.RecordSessionEnduroTest.KTM;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MOIA;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MOIA_REF;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NOW;
import static com.ridei.sessions.application.RecordSessionEnduroTest.ROGER;
import static com.ridei.sessions.application.RecordSessionEnduroTest.upload;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.application.port.in.SessionsAdminUseCase.GateImpact;
import com.ridei.sessions.application.port.in.SessionsAdminUseCase.ReviewItem;
import com.ridei.sessions.application.port.in.SessionsAdminUseCase.ReviewKind;
import com.ridei.sessions.application.port.in.SessionsAdminUseCase.ReviewPage;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.GaragePort;

class SessionsAdminServiceTest {

    static final RiderId ANNA = RiderId.of("00000000-0000-4000-8000-0000000000a2");
    static final RiderId PAU = RiderId.of("00000000-0000-4000-8000-0000000000a3");
    static final RiderId JAN = RiderId.of("00000000-0000-4000-8000-0000000000a4");

    final Map<VenueId, SiteVenue> catalogState = new LinkedHashMap<>();
    InMemorySessions sessions;
    ProcessingTestKit kit;
    RecordSessionService record;
    GateProposalService proposals;
    SessionsAdminService admin;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessions();
        kit = new ProcessingTestKit(sessions, new InMemoryTelemetry(), new ProcessingTestKit.FakeSiteCatalog(catalogState::values),
            Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        proposals = kit.gateProposalService();
        admin = kit.adminService();
    }

    private void catalog(SiteVenue venue) {
        catalogState.clear();
        catalogState.put(venue.id(), venue);
    }

    private SessionId recorded(RiderId rider) {
        SessionId id = SessionId.newId();
        record.record(upload(id, rider, MOIA_REF.id(), CORRIOLS.id(), null, null, null, MoiaFixture.session()));
        return id;
    }

    @Test
    @DisplayName("END-13 i END-52 c — GATE_DISCARDED: la proposta descartada amb NOT_THE_START per 2 pilots, amb els noms de les sessions")
    void gateDiscarded() {
        catalog(MOIA_NO_GATE);
        SessionId mine = recorded(ROGER);
        SessionId other = recorded(ANNA);
        recorded(PAU);
        GateProposal proposal = sessions.store.get(mine).processing().gateProposal();
        proposals.discard(ROGER, mine, GateDiscardReason.NOT_THE_START);
        assertThat(admin.reviewQueue(null, null, 0, 50).content()).isEmpty();
        proposals.discard(ANNA, other, GateDiscardReason.NOT_THE_START);

        ReviewPage page = admin.reviewQueue(null, null, 0, 50);

        assertThat(page.content()).singleElement().satisfies(item -> {
            assertThat(item.kind()).isEqualTo(ReviewKind.GATE_DISCARDED);
            assertThat(item.venueId()).isEqualTo(MOIA_REF.id());
            assertThat(item.venueName()).isEqualTo(MOIA_REF.name());
            assertThat(item.trackId()).isEqualTo(CORRIOLS.id());
            assertThat(item.trackName()).isEqualTo(CORRIOLS.name());
            assertThat(item.line()).isEqualTo(Gate.of(proposal.left(), proposal.right()));
            assertThat(item.riderCount()).isEqualTo(2);
            assertThat(item.since()).isEqualTo(NOW);
            assertThat(item.oppositeRiderCount()).isNull();
            assertThat(item.crossingCount()).isNull();
        });
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(admin.reviewQueue(VenueId.of("10000000-0000-4000-8000-0000000000ff"), null, 0, 50).content()).isEmpty();
    }

    @Test
    @DisplayName("C§1.13 — GATE_DISCARDED desapareix quan l'administrador desactiva les propostes de la pista")
    void gateDiscardedDisappearsWhenProposalsAreDisabled() {
        catalog(MOIA_NO_GATE);
        SessionId mine = recorded(ROGER);
        SessionId other = recorded(ANNA);
        proposals.discard(ROGER, mine, GateDiscardReason.NOT_THE_START);
        proposals.discard(ANNA, other, GateDiscardReason.NOT_THE_START);

        catalog(new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK),
            List.of(new SiteTrack(CORRIOLS, null, null, true, List.of()))));
        kit.changes.log.add(new com.ridei.sessions.domain.model.CatalogChange(1, com.ridei.sessions.domain.model.CatalogChangeType.GATE_PROPOSALS_CHANGED,
            MOIA_REF.id(), CORRIOLS.id(), null, null, NOW));
        kit.consumer().consumeBatch();

        assertThat(admin.reviewQueue(null, null, 0, 50).content()).isEmpty();
    }

    @Test
    @DisplayName("END-87 d i R88 — GATE_TO_FLIP es calcula en consultar; desestimar-lo el treu; amb paginació")
    void gateToFlip() {
        catalog(MOIA);
        recorded(ROGER);
        List<GateCrossingRecord> crossings = new ArrayList<>();
        crossings(crossings, ROGER, LapDirection.GATE);
        crossings(crossings, ANNA, LapDirection.REVERSE);
        crossings(crossings, PAU, LapDirection.REVERSE);
        crossings(crossings, JAN, LapDirection.REVERSE);
        kit.gates.crossings.put(SessionId.newId(), crossings);

        ReviewItem item = admin.reviewQueue(null, CORRIOLS.id(), 0, 50).content().get(0);

        assertThat(item.kind()).isEqualTo(ReviewKind.GATE_TO_FLIP);
        assertThat(item.line()).isEqualTo(GATE.line());
        assertThat(item.riderCount()).isEqualTo(4);
        assertThat(item.oppositeRiderCount()).isEqualTo(3);
        assertThat(item.crossingCount()).isEqualTo(12);
        assertThat(item.trackName()).isEqualTo(CORRIOLS.name());

        admin.dismissGateFlipWarning(CORRIOLS.id());
        admin.dismissGateFlipWarning(CORRIOLS.id());
        assertThat(admin.reviewQueue(null, null, 0, 50).content()).isEmpty();
    }

    @Test
    @DisplayName("C§1.13 — paginació: content, page, size, totalElements i totalPages")
    void pagination() {
        catalog(MOIA_NO_GATE);
        SessionId mine = recorded(ROGER);
        SessionId other = recorded(ANNA);
        proposals.discard(ROGER, mine, GateDiscardReason.NOT_THE_START);
        proposals.discard(ANNA, other, GateDiscardReason.NOT_THE_START);

        ReviewPage page = admin.reviewQueue(null, null, 1, 1);

        assertThat(page.content()).isEmpty();
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(1);
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.totalPages()).isEqualTo(1);
    }

    @Test
    @DisplayName("END-53 i R60 — gate-impact: voltes i pilots de la porta actual; variantCount 0")
    void gateImpact() {
        catalog(MOIA);
        SessionId mine = recorded(ROGER);
        SessionId other = recorded(ANNA);
        int laps = sessions.store.get(mine).timing().laps().size() + sessions.store.get(other).timing().laps().size();

        GateImpact impact = admin.gateImpact(CORRIOLS.id());

        assertThat(impact).isEqualTo(new GateImpact(laps, 2, 0));
        assertThat(laps).isPositive();
    }

    private static void crossings(List<GateCrossingRecord> into, RiderId rider, LapDirection direction) {
        for (int i = 0; i < 3; i++) {
            into.add(new GateCrossingRecord(SessionId.newId(), rider, CORRIOLS.id(), GATE.id(), NOW.minus(Duration.ofDays(10 + i)), direction));
        }
    }
}
