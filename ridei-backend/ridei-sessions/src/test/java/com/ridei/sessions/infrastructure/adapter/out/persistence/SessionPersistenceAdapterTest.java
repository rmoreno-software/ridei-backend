package com.ridei.sessions.infrastructure.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import com.ridei.sessions.domain.CalafatFixture;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.PaddockTrip;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.SessionProcessing;
import com.ridei.sessions.domain.model.Stop;
import com.ridei.sessions.domain.model.StopKind;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;

/** Anada i tornada domini → entitat → domini, sense base de dades (l'SQL de V5 el prova MigrationsIT). */
class SessionPersistenceAdapterTest {

    private static final Instant T0 = Instant.parse("2026-06-14T08:00:00Z");
    private static final RiderId ROGER = RiderId.of("50000000-0000-4000-8000-000000000001");
    private static final VenueRef MOIA = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000001"), "Enduro Moià");
    private static final VenueRef OTHER = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000002"), "Altre");
    private static final TrackRef CORRIOLS = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000001"), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);

    private final AtomicReference<SessionJpaEntity> stored = new AtomicReference<>();
    private SessionPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        SessionJpaRepository repository = mock(SessionJpaRepository.class);
        when(repository.findById(any())).thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(repository.save(any())).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        adapter = new SessionPersistenceAdapter(repository, Jackson2ObjectMapperBuilder.json().build());
    }

    @Test
    @DisplayName("D15 — una sessió de circuit es desa i es llegeix igual que abans")
    void circuitSessionRoundTrip() {
        Telemetry telemetry = Telemetry.recorded(CalafatFixture.ride(3, s -> 40.0, 10, 0, false, 1));
        Session session = Session.record(SessionId.newId(), ROGER, CalafatFixture.LAYOUT, CalafatFixture.R6,
            null, Conditions.UNKNOWN, null, null, telemetry, T0);

        Session read = roundTrip(session);

        assertThat(read.layout()).isEqualTo(session.layout());
        // la distància de cada volta es desa arrodonida a 0,1 m, com abans
        assertThat(read.timing()).usingRecursiveComparison()
            .withComparatorForFields((Double a, Double b) -> Math.abs(a - b) <= 0.05 ? 0 : a.compareTo(b), "laps.distanceMeters")
            .isEqualTo(session.timing());
        assertThat(read.association()).isEqualTo(session.association());
        assertThat(read.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(read.processing()).isEqualTo(session.processing());
        assertThat(read.bestLap().map(Lap::durationMillis)).isEqualTo(session.bestLap().map(Lap::durationMillis));
        assertThat(read.name()).isEqualTo(CalafatFixture.LAYOUT.layoutName());
    }

    @Test
    @DisplayName("END-42 — una sessió de xarxa conserva associació, mètriques, parades, proposta, pauses i voltes")
    void networkSessionRoundTrip() {
        Lap timed = Lap.network(1, T0, 600_000L, 10_000, LapValidity.VALID, null, true, 540_000L,
            LapDirection.GATE, true, GateStatus.PENDING_REVIEW);
        Lap gap = Lap.network(2, null, null, 9_500, LapValidity.GPS_GAP, null, false, null,
            LapDirection.REVERSE, null, GateStatus.PENDING_REVIEW);
        SessionProcessing processing = new SessionProcessing(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD,
            ProcessingState.PROCESSED,
            new SessionMetrics(6_000_000, 5_000_000, 42_000, 812L, AltitudeSource.BAROMETER, 2),
            List.of(new Stop(T0.plusSeconds(600), 60_000, StopKind.OFF_ROAD, true),
                new Stop(T0.plusSeconds(1800), 30_000, StopKind.OFF_ROAD, false)),
            List.of(new PaddockTrip(T0.plusSeconds(600), 120_000)),
            true,
            new GateProposal(GeoPoint.of(41.81, 2.10), GeoPoint.of(41.8101, 2.1001), 7, 3),
            new TraceBounds(41.80, 2.09, 41.83, 2.12), null, new TrackContext(false, true));
        Session session = Session.reconstitute(SessionId.newId(), ROGER,
            new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.TRACK, MOIA, CORRIOLS, null, List.of(), null),
            null, CalafatFixture.R6, null, Conditions.UNKNOWN, null, null, T0, T0.plusSeconds(6000),
            new LapTiming(List.of(timed, gap), 0, false), processing,
            new Continuation(SessionId.newId(), null), List.of(new Pause(T0.plusSeconds(100), T0.plusSeconds(200))), T0, T0);

        Session read = roundTrip(session);

        assertThat(read.layout()).isNull();
        assertThat(read.name()).isNull();
        assertThat(read.association()).isEqualTo(session.association());
        assertThat(read.processing()).isEqualTo(session.processing());
        assertThat(read.timing()).isEqualTo(session.timing());
        assertThat(read.continuation()).isEqualTo(session.continuation());
        assertThat(read.pauses()).isEqualTo(session.pauses());
        assertThat(stored.get().bestLapMs).isNull();
        assertThat(stored.get().idealLapMs).isNull();
    }

    @Test
    @DisplayName("END-19 — l'empat conserva els candidats i la sessió sense recinte el pin suggerit")
    void pendingAssociationsRoundTrip() {
        SessionAssociation tie = new SessionAssociation(AssociationStatus.VENUE_TIE, FixedLevel.NONE,
            null, null, null, List.of(MOIA, OTHER), null);
        SessionAssociation noVenue = new SessionAssociation(AssociationStatus.NO_VENUE, FixedLevel.NONE,
            null, null, null, List.of(), GeoPoint.of(41.82, 2.11));
        SessionAssociation pendingTrack = new SessionAssociation(AssociationStatus.PENDING_TRACK, FixedLevel.VENUE,
            MOIA, null, null, List.of(), null);

        for (SessionAssociation association : List.of(tie, noVenue, pendingTrack, SessionAssociation.fixedNoVenue())) {
            Session session = Session.reconstitute(SessionId.newId(), ROGER, association, null, CalafatFixture.R6,
                "Matí", Conditions.UNKNOWN, null, null, T0, T0.plusSeconds(60), LapTiming.NONE,
                SessionProcessing.pending(TimingModel.NONE, ProcessingProfile.OFF_ROAD, null, AltitudeSource.GPS),
                Continuation.NONE, List.of(), T0, T0);

            Session read = roundTrip(session);

            assertThat(read.association()).isEqualTo(association);
            assertThat(read.processing()).isEqualTo(session.processing());
            assertThat(read.timing().laps()).isEmpty();
        }
    }

    private Session roundTrip(Session session) {
        stored.set(null);
        adapter.save(session);
        return adapter.findById(session.id()).orElseThrow();
    }
}
