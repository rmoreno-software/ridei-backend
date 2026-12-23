package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.GateFlipDismissal;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort.CurrentGate;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.GateFlipDismissalRepositoryPort;

/** Descarts de propostes, creuaments de la porta i desestimacions de l'avís de girar-la (R57, R88, D8). */
@Component
class GatePersistenceAdapter implements GateDiscardRepositoryPort, GateCrossingRepositoryPort, GateFlipDismissalRepositoryPort {

    private final NamedParameterJdbcTemplate jdbc;
    private final JpaFlush jpa;

    GatePersistenceAdapter(NamedParameterJdbcTemplate jdbc, JpaFlush jpa) {
        this.jdbc = jdbc;
        this.jpa = jpa;
    }

    @Override
    public void save(GateDiscard d) {
        Map<String, Object> params = new HashMap<>();
        params.put("track", d.trackId().value());
        params.put("rider", d.riderId().value());
        params.put("key", d.proposalKey());
        params.put("leftLat", d.left().latitude());
        params.put("leftLon", d.left().longitude());
        params.put("rightLat", d.right().latitude());
        params.put("rightLon", d.right().longitude());
        params.put("reason", d.reason().name());
        params.put("at", Timestamp.from(d.discardedAt()));
        jdbc.update("""
            INSERT INTO gate_discard (track_id, rider_id, proposal_key, left_lat, left_lon, right_lat, right_lon, reason, discarded_at)
            VALUES (:track, :rider, :key, :leftLat, :leftLon, :rightLat, :rightLon, :reason, :at)
            ON CONFLICT (track_id, rider_id, proposal_key, reason) DO NOTHING
            """, params);
    }

    @Override
    public List<GateDiscard> findByTrackAndRider(TrackId trackId, RiderId riderId) {
        return jdbc.query("SELECT * FROM gate_discard WHERE track_id = :track AND rider_id = :rider",
            Map.of("track", trackId.value(), "rider", riderId.value()), (rs, i) -> discard(rs));
    }

    @Override
    public List<GateDiscard> findByTrack(TrackId trackId, Instant since) {
        return jdbc.query("SELECT * FROM gate_discard WHERE track_id = :track AND discarded_at >= :since",
            Map.of("track", trackId.value(), "since", Timestamp.from(since)), (rs, i) -> discard(rs));
    }

    @Override
    public List<TrackId> tracksWithNotTheStartDiscards() {
        return jdbc.query("SELECT DISTINCT track_id FROM gate_discard WHERE reason = 'NOT_THE_START'", Map.of(),
            (rs, i) -> TrackId.of(rs.getObject("track_id", UUID.class)));
    }

    @Override
    public void deleteByTrack(TrackId trackId) {
        jdbc.update("DELETE FROM gate_discard WHERE track_id = :track", Map.of("track", trackId.value()));
    }

    private static GateDiscard discard(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new GateDiscard(TrackId.of(rs.getObject("track_id", UUID.class)), new RiderId(rs.getObject("rider_id", UUID.class)),
            GeoPoint.of(rs.getDouble("left_lat"), rs.getDouble("left_lon")), GeoPoint.of(rs.getDouble("right_lat"), rs.getDouble("right_lon")),
            GateDiscardReason.valueOf(rs.getString("reason")), rs.getTimestamp("discarded_at").toInstant());
    }

    @Override
    public void replaceForSession(SessionId sessionId, List<GateCrossingRecord> crossings) {
        jpa.flush();
        jdbc.update("DELETE FROM gate_crossing WHERE session_id = :session", Map.of("session", sessionId.value()));
        if (crossings.isEmpty()) return;
        MapSqlParameterSource[] batch = crossings.stream().map(c -> new MapSqlParameterSource()
            .addValue("session", c.sessionId().value()).addValue("rider", c.riderId().value()).addValue("track", c.trackId().value())
            .addValue("gate", c.gateId()).addValue("at", Timestamp.from(c.crossedAt())).addValue("direction", c.direction().name()))
            .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("""
            INSERT INTO gate_crossing (session_id, rider_id, track_id, gate_id, crossed_at, direction)
            VALUES (:session, :rider, :track, :gate, :at, :direction)
            """, batch);
    }

    @Override
    public List<CurrentGate> currentGates(Instant since) {
        return jdbc.query("""
            SELECT DISTINCT ON (track_id) track_id, gate_id FROM gate_crossing
            WHERE crossed_at >= :since ORDER BY track_id, crossed_at DESC""",
            Map.of("since", Timestamp.from(since)),
            (rs, i) -> new CurrentGate(TrackId.of(rs.getObject("track_id", UUID.class)), rs.getObject("gate_id", UUID.class)));
    }

    @Override
    public List<GateCrossingRecord> findByGate(TrackId trackId, UUID gateId, Instant since) {
        return jdbc.query("SELECT * FROM gate_crossing WHERE track_id = :track AND gate_id = :gate AND crossed_at >= :since",
            Map.of("track", trackId.value(), "gate", gateId, "since", Timestamp.from(since)),
            (rs, i) -> new GateCrossingRecord(new SessionId(rs.getObject("session_id", UUID.class)),
                new RiderId(rs.getObject("rider_id", UUID.class)), TrackId.of(rs.getObject("track_id", UUID.class)),
                rs.getObject("gate_id", UUID.class), rs.getTimestamp("crossed_at").toInstant(), LapDirection.valueOf(rs.getString("direction"))));
    }

    @Override
    public void save(GateFlipDismissal d) {
        jdbc.update("""
            INSERT INTO gate_flip_dismissal (track_id, gate_id, dismissed_at) VALUES (:track, :gate, :at)
            ON CONFLICT (track_id, gate_id) DO UPDATE SET dismissed_at = EXCLUDED.dismissed_at
            """, Map.of("track", d.trackId().value(), "gate", d.gateId(), "at", Timestamp.from(d.dismissedAt())));
    }

    @Override
    public Optional<GateFlipDismissal> find(TrackId trackId, UUID gateId) {
        return jdbc.query("SELECT * FROM gate_flip_dismissal WHERE track_id = :track AND gate_id = :gate",
            Map.of("track", trackId.value(), "gate", gateId),
            (rs, i) -> new GateFlipDismissal(trackId, gateId, rs.getTimestamp("dismissed_at").toInstant())).stream().findFirst();
    }

    @Override
    public void deleteDismissalsByTrack(TrackId trackId) {
        jdbc.update("DELETE FROM gate_flip_dismissal WHERE track_id = :track", Map.of("track", trackId.value()));
    }
}
