package com.ridei.sessions.application;

import static com.ridei.sessions.application.RecordSessionEnduroTest.CORRIOLS;
import static com.ridei.sessions.application.RecordSessionEnduroTest.KTM;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MOIA;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NACIONAL;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NOW;
import static com.ridei.sessions.application.RecordSessionEnduroTest.ROGER;
import static com.ridei.sessions.application.RecordSessionEnduroTest.atMoia;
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
import com.ridei.sessions.domain.exception.NotAvailableForTimingModelException;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.port.out.GaragePort;

/** C§1.8 "Altres endpoints de sessió amb els models NETWORK i NONE". */
class TimingModelGuardTest {

    InMemorySessions sessions;
    LapAnalysisService analysis;
    PersonalRecordsService records;
    ListSessionsService list;
    SessionId network;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessions();
        InMemoryTelemetry telemetry = new InMemoryTelemetry();
        ProcessingTestKit kit = new ProcessingTestKit(sessions, telemetry, ProcessingTestKit.FakeSiteCatalog.of(MOIA),
            Clock.fixed(NOW, ZoneOffset.UTC));
        GaragePort garage = id -> id.equals(KTM.motorbikeId()) ? Optional.of(KTM) : Optional.empty();
        network = SessionId.newId();
        kit.recordService(garage).record(atMoia(network, MoiaFixture.session()));
        assertThat(sessions.store.get(network).timingModel()).isEqualTo(TimingModel.NETWORK);
        assertThat(sessions.store.get(network).timing().laps()).isNotEmpty();
        analysis = new LapAnalysisService(sessions, telemetry);
        records = new PersonalRecordsService(sessions, new ManualLapTimeUseCasesTest.InMemoryManualLapTimes());
        list = new ListSessionsService(sessions, telemetry);
    }

    @Test
    @DisplayName("C§1.8 — traça, traça ideal, comparació i corbes d'una sessió de xarxa: 422 NOT_AVAILABLE_FOR_TIMING_MODEL")
    void analysisIsNotAvailable() {
        assertThatThrownBy(() -> analysis.trace(ROGER, network, 1)).isInstanceOf(NotAvailableForTimingModelException.class);
        assertThatThrownBy(() -> analysis.idealTrace(ROGER, network)).isInstanceOf(NotAvailableForTimingModelException.class);
        assertThatThrownBy(() -> analysis.compare(ROGER, network, 1, new LapReference.BestLap()))
            .isInstanceOf(NotAvailableForTimingModelException.class);
        assertThatThrownBy(() -> analysis.analyze(ROGER, network)).isInstanceOf(NotAvailableForTimingModelException.class);
    }

    @Test
    @DisplayName("C§1.8 — les sessions sense traçat no surten a /records ni a la volta de referència, i el filtre per traçat o pista no falla")
    void recordsAndListsIgnoreSessionsWithoutLayout() {
        assertThat(records.records(ROGER, null, null)).isEmpty();
        assertThat(analysis.reference(ROGER, NACIONAL, KTM.motorbikeId())).isEmpty();
        assertThat(list.list(new ListSessionsQuery(ROGER, null, NACIONAL, null))).isEmpty();
        assertThat(list.list(new ListSessionsQuery(ROGER, null, null, CORRIOLS.id(), null))).extracting(s -> s.session().id())
            .containsExactly(network);
    }
}
