package com.ridei.sessions.infrastructure.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.ridei.sessions.SessionsIntegrationTest;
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
import com.ridei.sessions.domain.model.LapSource;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.SessionProcessing;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.domain.port.out.CatalogChangeCursorPort;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;

/**
 * V5 i el cablejat (pla D9): el context arrenca amb {@code ddl-auto: validate}, una sessió d'abans
 * de la feature queda com a circuit tancat fixat (R89), una sessió de xarxa fa el viatge d'anada i
 * tornada, i les consultes SQL natives s'executen contra Postgres.
 */
class MigrationsIT extends SessionsIntegrationTest {

    private static final RiderId ROGER = RiderId.of("00000000-0000-4000-8000-0000000000a1");
    private static final MotorbikeSnapshot KTM = new MotorbikeSnapshot(
        MotorbikeId.of("40000000-0000-4000-8000-000000000002"), "KTM 300 EXC", "ENDURO", "OFF_ROAD");
    private static final VenueRef MOIA = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000001"), "Enduro Moià");
    private static final TrackRef CORRIOLS = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000001"), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);

    @Autowired ApplicationContext context;
    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired SessionRepositoryPort sessions;
    @Autowired CatalogChangeCursorPort cursor;
    @Autowired GateCrossingRepositoryPort gateCrossings;
    @Autowired GateDiscardRepositoryPort gateDiscards;
    @Autowired EngineHoursRepositoryPort engineHours;

    @Test
    @DisplayName("D9 — el context arrenca: les dues instàncies del catàleg, el worker i el lector del registre programats")
    void contextIsWired() {
        assertThat(context.containsBean("riderCatalog")).isTrue();
        assertThat(context.containsBean("serviceCatalog")).isTrue();
        assertThat(context.getBeansOfType(ScheduledTaskHolder.class).values().stream()
            .mapToInt(holder -> holder.getScheduledTasks().size()).sum()).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("END-99 i R89 — una sessió d'abans de V5 queda ASSOCIATED, fixada a LAYOUT, cronometrada pel traçat i processada")
    void legacySessionsAfterV5() {
        String schema = "legacy_" + UUID.randomUUID().toString().replace("-", "");
        Flyway.configure().dataSource(dataSource).schemas(schema).locations("classpath:db/migration").target("4").load().migrate();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO " + schema + ".riding_session (id, rider_id, name, venue_id, venue_name, track_name, layout_id, "
            + "layout_name, layout_path, finish_line, sector_count, motorbike_id, motorbike_name, started_at, ended_at, "
            + "reversed_direction, best_lap_ms, valid_lap_count, created_at, updated_at) VALUES (?, ?, 'Tanda', ?, 'Circuit', 'Velocitat', "
            + "?, 'Oval', '[[41.0, 2.0], [41.001, 2.0], [41.001, 2.001]]'::jsonb, '[[41.0, 1.9999], [41.0, 2.0001]]'::jsonb, 3, ?, "
            + "'Yamaha R6', now() - interval '1 day', now() - interval '23 hours', false, 90000, 1, now(), now())",
            id, ROGER.value(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("INSERT INTO " + schema + ".session_lap (session_id, lap_number, started_at, duration_ms, sector_ms, distance_m, "
            + "validity, has_stop) VALUES (?, 1, now() - interval '1 day', 90000, '{30000,30000,30000}', 2000, 'VALID', false)", id);

        Flyway.configure().dataSource(dataSource).schemas(schema).locations("classpath:db/migration").load().migrate();

        Map<String, Object> row = jdbc.queryForMap("SELECT association_status, fixed_level, timing_model, processing_profile, "
            + "processing_state, layout_timeable, track_id FROM " + schema + ".riding_session WHERE id = ?", id);
        assertThat(row).containsEntry("association_status", "ASSOCIATED").containsEntry("fixed_level", "LAYOUT")
            .containsEntry("timing_model", "LAYOUT").containsEntry("processing_profile", "CIRCUIT")
            .containsEntry("processing_state", "PROCESSED").containsEntry("layout_timeable", true);
        assertThat(row.get("track_id")).isNull();
        assertThat(jdbc.queryForObject("SELECT source FROM " + schema + ".session_lap WHERE session_id = ?", String.class, id))
            .isEqualTo("GPS");
    }

    @Test
    @DisplayName("END-02 i END-57 — una sessió de xarxa es desa i es torna a llegir igual: associació, processament i volta sense temps")
    void networkSessionRoundTrip() {
        Session saved = network();
        tx().executeWithoutResult(status -> sessions.save(saved));

        Session read = tx().execute(status -> sessions.findById(saved.id())).orElseThrow();

        assertThat(read.association()).isEqualTo(saved.association());
        assertThat(read.processing().state()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(read.processing().metrics()).isEqualTo(saved.processing().metrics());
        assertThat(read.processing().gateProposal()).isEqualTo(saved.processing().gateProposal());
        assertThat(read.processing().trackContext()).isEqualTo(saved.processing().trackContext());
        assertThat(read.timing().laps()).containsExactlyElementsOf(saved.timing().laps());
        List<Session> onTrack = tx().execute(status -> sessions.findByTrack(CORRIOLS.id()));
        assertThat(onTrack).extracting(Session::id).contains(saved.id());
    }

    @Test
    @DisplayName("D9 — les consultes natives de V5 s'executen: cursor FOR UPDATE, portes actuals (DISTINCT ON), descarts, bbox i backfills")
    void nativeQueriesRun() {
        tx().executeWithoutResult(status -> {
            long seq = cursor.lastSeq();
            cursor.save(seq + 7);
            assertThat(cursor.lastSeq()).isEqualTo(seq + 7);
        });
        tx().executeWithoutResult(status -> {
            assertThat(gateCrossings.currentGates(Instant.now().minus(90, ChronoUnit.DAYS))).isNotNull();
            assertThat(gateDiscards.tracksWithNotTheStartDiscards()).isNotNull();
            assertThat(sessions.findWithoutVenueIntersecting(new TraceBounds(41.0, 2.0, 41.1, 2.1))).isNotNull();
            assertThat(sessions.findLackingTrackRef()).isNotNull();
            assertThat(engineHours.findSessionsWithout()).isNotNull();
        });
    }

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    private static Session network() {
        Instant start = Instant.parse("2026-06-14T08:00:00Z");
        SessionId id = SessionId.of(UUID.randomUUID());
        Lap gap = new Lap(1, start.plusSeconds(120), null, List.of(), 10_000, LapValidity.GPS_GAP, null, false, null,
            LapDirection.GATE, false, GateStatus.PENDING_REVIEW, LapSource.GPS);
        SessionProcessing processing = new SessionProcessing(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD, ProcessingState.PROCESSED,
            new SessionMetrics(6_000_000, 5_520_000, 32_500, 540L, AltitudeSource.BAROMETER, 1), List.of(), List.of(), false,
            new GateProposal(GeoPoint.of(41.8101, 2.1001), GeoPoint.of(41.8101, 2.1003), 5, 3),
            new TraceBounds(41.80, 2.09, 41.83, 2.12), AltitudeSource.BAROMETER, new TrackContext(false, false));
        return Session.reconstitute(id, ROGER,
            new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.NONE, MOIA, CORRIOLS, null, List.of(), null),
            null, KTM, null, Conditions.UNKNOWN, null, null, start, start.plusSeconds(6_000), new LapTiming(List.of(gap), 0, false),
            processing, Continuation.NONE, List.of(), start, start);
    }
}
