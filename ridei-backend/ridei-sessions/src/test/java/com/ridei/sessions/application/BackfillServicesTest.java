package com.ridei.sessions.application;

import static com.ridei.sessions.application.RecordSessionEnduroTest.KTM;
import static com.ridei.sessions.application.RecordSessionEnduroTest.MX;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NACIONAL;
import static com.ridei.sessions.application.RecordSessionEnduroTest.NOW;
import static com.ridei.sessions.application.RecordSessionEnduroTest.ROGER;
import static com.ridei.sessions.application.RecordSessionEnduroTest.TWO_TRACKS;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.application.SessionUseCasesTest.InMemorySessions;
import com.ridei.sessions.application.SessionUseCasesTest.InMemoryTelemetry;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.EngineHoursOrigin;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackGeometry;
import com.ridei.sessions.domain.service.ProcessingPolicy;
import com.ridei.sessions.domain.service.SessionMetricsCalculator;

/** Tasques d'arrencada: referències de pista (D10) i hores inicials (R81, END-63). */
class BackfillServicesTest {

    static final LayoutSnapshot OLD_NACIONAL = new LayoutSnapshot(TWO_TRACKS.id(), TWO_TRACKS.ref().name(), null, NACIONAL, "Nacional",
        TrackGeometry.of(Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT),
            List.of(MoiaFixture.ORIGIN, MoiaFixture.VAN, MoiaFixture.GATE_LEFT)));

    InMemorySessions sessions;
    InMemoryTelemetry telemetry;
    ProcessingTestKit kit;
    BackfillTrackRefsService trackRefs;
    BackfillEngineHoursService hours;

    @BeforeEach
    void setUp() {
        sessions = new InMemorySessions();
        telemetry = new InMemoryTelemetry();
        kit = new ProcessingTestKit(sessions, telemetry, ProcessingTestKit.FakeSiteCatalog.of(TWO_TRACKS), Clock.fixed(NOW, ZoneOffset.UTC));
        trackRefs = new BackfillTrackRefsService(sessions, kit.catalog);
        hours = new BackfillEngineHoursService(sessions, telemetry, kit.engineHours, ProcessingTestKit.SETTINGS);
    }

    private Session legacy(Telemetry samples, Duration length) {
        SessionId id = SessionId.newId();
        Session session = Session.reconstitute(id, ROGER, OLD_NACIONAL, KTM, "Antiga", Conditions.UNKNOWN, null, null,
            MoiaFixture.START, MoiaFixture.START.plus(length), LapTiming.NONE, NOW.minus(Duration.ofDays(200)), NOW.minus(Duration.ofDays(200)));
        sessions.save(session);
        if (samples != null) telemetry.save(id, samples);
        return session;
    }

    private void refreshPendingHours() {
        kit.engineHours.sessionsWithout.clear();
        sessions.store.keySet().stream().filter(id -> !kit.engineHours.store.containsKey(id)).forEach(kit.engineHours.sessionsWithout::add);
    }

    private int runHours() {
        refreshPendingHours();
        int done = 0;
        for (SessionId id : hours.pending()) if (hours.backfill(id)) done++;
        return done;
    }

    @Test
    @DisplayName("D10 — les sessions antigues reben la pista, la disciplina i el tipus del seu traçat; fixades a LAYOUT; idempotent")
    void resolvesTrackRefs() {
        Session old = legacy(Telemetry.recorded(MoiaFixture.session()), Duration.ofMinutes(100));
        assertThat(trackRefs.pending()).containsExactly(old.id());

        assertThat(trackRefs.backfill(old.id())).isTrue();

        Session after = sessions.store.get(old.id());
        assertThat(after.association().track()).isEqualTo(MX);
        assertThat(after.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(after.association().layout().id()).isEqualTo(NACIONAL);
        assertThat(after.timingModel()).isEqualTo(TimingModel.LAYOUT);
        assertThat(trackRefs.pending()).isEmpty();
        assertThat(trackRefs.backfill(old.id())).isFalse();
    }

    @Test
    @DisplayName("END-63 i R81 — hores inicials: amb traça, el temps en moviment amb el perfil de R54; sense, la durada estimada; espera D10; una segona execució no canvia res")
    void backfillsEngineHours() {
        Telemetry samples = Telemetry.recorded(MoiaFixture.session());
        Session withTrace = legacy(samples, Duration.ofMinutes(100));
        Session withoutTrace = legacy(null, Duration.ofHours(6));

        assertThat(runHours()).isZero();
        assertThat(kit.engineHours.store).isEmpty();

        trackRefs.pending().forEach(trackRefs::backfill);
        assertThat(runHours()).isEqualTo(2);

        long expected = SessionMetricsCalculator.calculate(samples,
            ProcessingPolicy.decide(MX, true, KTM.categoryGroup()).profile(), List.<Pause>of(), ProcessingTestKit.SETTINGS).metrics().movingMillis();
        assertThat(kit.engineHours.store.get(withTrace.id()).millis()).isEqualTo(expected);
        assertThat(kit.engineHours.store.get(withTrace.id()).origin()).isEqualTo(EngineHoursOrigin.MEASURED);
        assertThat(kit.engineHours.store.get(withoutTrace.id()).millis()).isEqualTo(Duration.ofHours(6).toMillis());
        assertThat(kit.engineHours.store.get(withoutTrace.id()).origin()).isEqualTo(EngineHoursOrigin.ESTIMATED);

        assertThat(runHours()).isZero();
        assertThat(hours.backfill(withTrace.id())).isFalse();
    }
}
