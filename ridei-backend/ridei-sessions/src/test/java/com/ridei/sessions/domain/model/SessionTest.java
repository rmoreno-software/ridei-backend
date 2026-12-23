package com.ridei.sessions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.CalafatFixture;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.service.SessionProcessor;

class SessionTest {

    private static final Instant T0 = Instant.parse("2026-06-14T08:00:00Z");
    private static final VenueRef MOIA = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000001"), "Enduro Moià");
    private static final TrackRef CORRIOLS = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000001"), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);

    @Test
    @DisplayName("C§1.8 — amb el model NETWORK no hi ha millor volta ni volta ideal: només amb LAYOUT")
    void networkSessionHasNoBestNorIdealLap() {
        Lap lap = Lap.network(1, T0, 600_000L, 10_000, LapValidity.VALID, null, false, null,
            LapDirection.GATE, false, GateStatus.VERIFIED);
        SessionProcessing processing = new SessionProcessing(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD,
            ProcessingState.PROCESSED, null, List.of(), List.of(), false, null, null);
        Session session = Session.reconstitute(SessionId.newId(), RiderId.of("50000000-0000-4000-8000-000000000001"),
            new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.NONE, MOIA, CORRIOLS, null, List.of(), null),
            null, CalafatFixture.R6, null, Conditions.UNKNOWN, null, null, T0, T0.plusSeconds(3600),
            new LapTiming(List.of(lap), 0, false), processing, Continuation.NONE, List.of(), T0, T0);

        assertThat(session.bestLap()).isEmpty();
        assertThat(session.idealLap()).isEmpty();
        assertThat(session.timing().validLaps()).hasSize(1);
    }

    @Test
    @DisplayName("C§1.8 — les voltes de xarxa no tenen velocitat: el farciment de velocitats (R14 de sessions) no les toca")
    void networkLapsAreNotBackfilled() {
        Lap lap = Lap.network(1, T0, 600_000L, 10_000, LapValidity.VALID, null, false, null,
            LapDirection.GATE, false, GateStatus.VERIFIED);
        SessionProcessing processing = new SessionProcessing(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD,
            ProcessingState.PROCESSED, null, List.of(), List.of(), false, null, null);
        Session session = Session.reconstitute(SessionId.newId(), RiderId.of("50000000-0000-4000-8000-000000000001"),
            new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.NONE, MOIA, CORRIOLS, null, List.of(), null),
            null, CalafatFixture.R6, null, Conditions.UNKNOWN, null, null, T0, T0.plusSeconds(3600),
            new LapTiming(List.of(lap), 0, false), processing, Continuation.NONE, List.of(), T0, T0);

        assertThat(session.lacksLapSpeeds()).isFalse();
    }

    @Test
    @DisplayName("END-08 — enduro de circuit tancat (perfil off-road): una volta amb parada no pot ser la millor ni entrar a la ideal")
    void offRoadStopLapsAreNotBest() {
        Lap fastWithStop = new Lap(1, T0, 80_000, List.of(40_000L, 40_000L), 3_200, LapValidity.VALID, new SpeedRange(20, 90), true);
        Lap slowClean = new Lap(2, T0.plusSeconds(80), 90_000, List.of(45_000L, 45_000L), 3_200, LapValidity.VALID, new SpeedRange(20, 90), false);
        LapTiming timing = new LapTiming(List.of(fastWithStop, slowClean), 2, false);
        SessionProcessing offRoad = new SessionProcessing(TimingModel.LAYOUT, ProcessingProfile.OFF_ROAD, ProcessingState.PROCESSED,
            null, List.of(), List.of(), false, null, null);
        SessionProcessing circuit = new SessionProcessing(TimingModel.LAYOUT, ProcessingProfile.CIRCUIT, ProcessingState.PROCESSED,
            null, List.of(), List.of(), false, null, null);

        assertThat(session(timing, offRoad).bestLap()).contains(slowClean);
        assertThat(session(timing, offRoad).idealLap().orElseThrow().totalMillis()).isEqualTo(90_000);
        assertThat(session(timing, circuit).bestLap()).contains(fastWithStop);
    }

    private static Session session(LapTiming timing, SessionProcessing processing) {
        return Session.reconstitute(SessionId.newId(), RiderId.of("50000000-0000-4000-8000-000000000001"),
            SessionAssociation.fixedLayout(MOIA, null, new AssociatedLayout(CalafatFixture.LAYOUT.layoutId(), "Principal", true)),
            CalafatFixture.LAYOUT, CalafatFixture.R6, null, Conditions.UNKNOWN, null, null, T0, T0.plusSeconds(3600),
            timing, processing, Continuation.NONE, List.of(), T0, T0);
    }

    private static final MotorbikeSnapshot KTM = new MotorbikeSnapshot(
        MotorbikeId.of("40000000-0000-4000-8000-000000000002"), "KTM 300 EXC", "ENDURO", "OFF_ROAD");

    private static Session received() {
        return Session.received(SessionId.newId(), RiderId.of("50000000-0000-4000-8000-000000000001"),
            new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.NONE, MOIA, CORRIOLS, null, List.of(), null),
            KTM, null, null, null, null, Telemetry.recorded(MoiaFixture.session()), List.of(), AltitudeSource.GPS, Continuation.NONE, T0);
    }

    @Test
    @DisplayName("C§1.7 — mentre és PENDING: associació, moto, model i perfil ja decidits; sense mètriques, parades, anades al paddock ni voltes, i no és fora del recinte")
    void pendingShape() {
        Session session = received();

        assertThat(session.processingState()).isEqualTo(ProcessingState.PENDING);
        assertThat(session.timingModel()).isEqualTo(TimingModel.NETWORK);
        assertThat(session.processing().profile()).isEqualTo(ProcessingProfile.OFF_ROAD);
        assertThat(session.processing().metrics()).isNull();
        assertThat(session.processing().stops()).isEmpty();
        assertThat(session.processing().paddockTrips()).isEmpty();
        assertThat(session.timing().laps()).isEmpty();
        assertThat(session.processing().outsideVenue()).isFalse();
        assertThat(session.processing().altitudeSource()).isEqualTo(AltitudeSource.GPS);
        assertThat(session.motorbike()).isEqualTo(KTM);
        assertThat(session.name()).isNull();
        assertThat(session.startedAt()).isEqualTo(MoiaFixture.START);
    }

    @Test
    @DisplayName("D2 — en processar-la passa a PROCESSED; un reprocessament la marca REPROCESSING i conserva els resultats anteriors (§10 del funcional)")
    void processAndReprocess() {
        Session session = received();
        SiteVenue moia = new SiteVenue(MOIA, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK),
            List.of(new SiteVenue.SiteTrack(CORRIOLS, null,
                new SiteVenue.SiteGate(java.util.UUID.randomUUID(), Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT), GateStatus.VERIFIED),
                false, List.of())));

        session.applyProcessing(SessionProcessor.process(new SessionProcessor.Input(Telemetry.recorded(MoiaFixture.session()), List.of(),
            null, session.association(), "OFF_ROAD", moia, List.of(), null, ProcessingSettings.defaults())));

        assertThat(session.processingState()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(session.timing().laps()).hasSize(3);
        session.markReprocessing();
        assertThat(session.processingState()).isEqualTo(ProcessingState.REPROCESSING);
        assertThat(session.timing().laps()).hasSize(3);
        assertThat(session.processing().metrics()).isNotNull();

        Session pending = received();
        pending.markReprocessing();
        assertThat(pending.processingState()).isEqualTo(ProcessingState.PENDING);
    }
}
