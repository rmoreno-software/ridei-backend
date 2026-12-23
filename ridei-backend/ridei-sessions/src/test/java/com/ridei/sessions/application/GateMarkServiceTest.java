package com.ridei.sessions.application;

import static com.ridei.sessions.application.CatalogChangesConsumerTest.MOIA_NO_GATE;
import static com.ridei.sessions.application.RecordSessionEnduroTest.CORRIOLS;
import static com.ridei.sessions.application.RecordSessionEnduroTest.KTM;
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
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.application.port.in.GateMarkUseCase.Orientation;
import com.ridei.sessions.application.port.in.GateMarkUseCase.Preview;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.exception.GateDirectionDecidedException;
import com.ridei.sessions.domain.exception.GateDirectionRequiredException;
import com.ridei.sessions.domain.exception.GateProposalsDisabledException;
import com.ridei.sessions.domain.exception.NotATrailNetworkException;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.port.out.GaragePort;

class GateMarkServiceTest {

    /** La línia de sortida de la traça de Moià, en els dos sentits. */
    static final Gate START = Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT);
    /** Una línia per on la traça no passa. */
    static final Gate NOWHERE = Gate.of(MoiaFixture.PLANE.toGeo(new Vector(4000, 0)), MoiaFixture.PLANE.toGeo(new Vector(4010, 0)));

    InMemorySessions sessions;
    ProcessingTestKit kit;
    RecordSessionService record;
    GateMarkService marks;

    void setUp(SiteVenue... venues) {
        sessions = new InMemorySessions();
        kit = new ProcessingTestKit(sessions, new InMemoryTelemetry(), ProcessingTestKit.FakeSiteCatalog.of(venues),
            Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        record = kit.recordService(garage);
        marks = kit.gateMarkService();
    }

    @BeforeEach
    void moia() {
        setUp(MOIA_NO_GATE);
    }

    private SessionId recorded() {
        SessionId id = SessionId.newId();
        record.record(atMoia(id, MoiaFixture.session()));
        return id;
    }

    @Test
    @DisplayName("END-87 b i R88 — preview: compta els creuaments del pilot a totes les seves sessions i orienta la línia pel sentit majoritari, l'enviï com l'enviï")
    void previewOrientsByTheMajority() {
        SessionId first = recorded();
        Preview one = marks.preview(ROGER, first, START);
        assertThat(one.crossingCount()).isPositive();
        assertThat(one.directionRequired()).isFalse();

        recorded();
        Preview two = marks.preview(ROGER, first, START);
        Preview reversed = marks.preview(ROGER, first, START.reversed());

        assertThat(two.crossingCount()).isEqualTo(2 * one.crossingCount());
        assertThat(reversed.line()).isEqualTo(two.line());
        assertThat(kit.gateWriter.created).isEmpty();
    }

    @Test
    @DisplayName("END-87 b — amb sentit majoritari, MAJORITY crea la porta orientada i encua la pista; AS_SENT respon 422 GATE_DIRECTION_DECIDED")
    void markWithAMajority() {
        SessionId id = recorded();
        Preview preview = marks.preview(ROGER, id, START.reversed());

        assertThatThrownBy(() -> marks.mark(ROGER, id, START.reversed(), Orientation.AS_SENT))
            .isInstanceOf(GateDirectionDecidedException.class);
        Session result = marks.mark(ROGER, id, START.reversed(), Orientation.MAJORITY);

        assertThat(kit.gateWriter.created).containsEntry(CORRIOLS.id(), preview.line());
        assertThat(result.processingState()).isEqualTo(ProcessingState.REPROCESSING);
        assertThat(kit.queue.jobs).singleElement().satisfies(job -> assertThat(job.sessionId()).isEqualTo(id));
    }

    @Test
    @DisplayName("END-87 c — sense creuaments, directionRequired; MAJORITY respon 422 GATE_DIRECTION_REQUIRED i AS_SENT la crea tal com arriba")
    void markWithoutAMajority() {
        SessionId id = recorded();
        Preview preview = marks.preview(ROGER, id, NOWHERE);
        assertThat(preview.crossingCount()).isZero();
        assertThat(preview.directionRequired()).isTrue();
        assertThat(preview.line()).isEqualTo(NOWHERE);

        assertThatThrownBy(() -> marks.mark(ROGER, id, NOWHERE, Orientation.MAJORITY)).isInstanceOf(GateDirectionRequiredException.class);
        marks.mark(ROGER, id, NOWHERE.reversed(), Orientation.AS_SENT);

        assertThat(kit.gateWriter.created).containsEntry(CORRIOLS.id(), NOWHERE.reversed());
    }

    @Test
    @DisplayName("END-87 a i R58 — amb les propostes desactivades, marcar respon 422 GATE_PROPOSALS_DISABLED i no crea res")
    void proposalsDisabled() {
        setUp(new SiteVenue(MOIA_REF, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK),
            List.of(new SiteTrack(CORRIOLS, null, null, true, List.of()))));
        SessionId id = recorded();

        assertThatThrownBy(() -> marks.mark(ROGER, id, START, Orientation.MAJORITY)).isInstanceOf(GateProposalsDisabledException.class);
        assertThat(kit.gateWriter.created).isEmpty();
    }

    @Test
    @DisplayName("C§1.9 — en un circuit tancat, 422 NOT_A_TRAIL_NETWORK")
    void notATrailNetwork() {
        setUp(TWO_TRACKS);
        SessionId id = SessionId.newId();
        record.record(upload(id, ROGER, TWO_TRACKS.id(), MX.id(), NACIONAL, FixedLevel.LAYOUT, null, MoiaFixture.session()));

        assertThatThrownBy(() -> marks.preview(ROGER, id, START)).isInstanceOf(NotATrailNetworkException.class);
        assertThatThrownBy(() -> marks.mark(ROGER, id, START, Orientation.MAJORITY)).isInstanceOf(NotATrailNetworkException.class);
    }
}
