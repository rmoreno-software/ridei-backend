package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort;

/**
 * Cua {@code processing_job} (pla §0.10). El lock de pista és {@code pg_try_advisory_xact_lock}: es
 * manté fins al commit de la transacció que el pren.
 */
@Component
class ProcessingQueueAdapter implements ProcessingQueuePort {

    private final NamedParameterJdbcTemplate jdbc;
    private final JpaFlush jpa;

    ProcessingQueueAdapter(NamedParameterJdbcTemplate jdbc, JpaFlush jpa) {
        this.jdbc = jdbc;
        this.jpa = jpa;
    }

    @Override
    public boolean tryLockTrack(TrackId trackId) {
        Boolean locked = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(:key)", Map.of("key", lockKey(trackId)), Boolean.class);
        return Boolean.TRUE.equals(locked);
    }

    @Override
    public boolean hasPending(TrackId trackId) {
        Boolean pending = jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM processing_job WHERE track_id = :track AND parked_at IS NULL)",
            Map.of("track", trackId.value()), Boolean.class);
        return Boolean.TRUE.equals(pending);
    }

    @Override
    public void enqueueUpload(SessionId sessionId, TrackId trackId, Instant now) {
        jpa.flush();
        // Ordre d'arribada: la seqüència de la taula.
        jdbc.update("""
            INSERT INTO processing_job (session_id, track_id, kind, order_key, not_before)
            VALUES (:session, :track, 'UPLOAD', nextval(pg_get_serial_sequence('processing_job', 'id')), :now)
            """, Map.of("session", sessionId.value(), "track", trackId.value(), "now", Timestamp.from(now)));
    }

    @Override
    public void enqueueReprocess(SessionId sessionId, TrackId trackId, Instant sessionStartedAt, Instant now) {
        jpa.flush();
        // Ordre de gravació. Si la sessió ja té una feina pendent (pujada o reprocessament), no se n'hi encua cap altra.
        jdbc.update("""
            INSERT INTO processing_job (session_id, track_id, kind, order_key, not_before)
            SELECT :session, :track, 'REPROCESS', :order, :now
            WHERE NOT EXISTS (SELECT 1 FROM processing_job WHERE session_id = :session AND parked_at IS NULL)
            ON CONFLICT (session_id) WHERE kind = 'REPROCESS' DO NOTHING
            """, Map.of("session", sessionId.value(), "track", trackId.value(), "order", sessionStartedAt.toEpochMilli(),
                "now", Timestamp.from(now)));
    }

    @Override
    public List<TrackId> tracksWithReadyJobs(Instant now) {
        return jdbc.query("""
            SELECT DISTINCT track_id FROM processing_job
            WHERE parked_at IS NULL AND track_id IS NOT NULL AND not_before <= :now
            """, Map.of("now", Timestamp.from(now)), (rs, i) -> TrackId.of(rs.getObject("track_id", UUID.class)));
    }

    @Override
    public Optional<Job> nextJob(TrackId trackId, Instant now) {
        // La primera de la pista; si encara no és a punt (reintent), la pista espera (R79).
        return jdbc.query("""
            SELECT id, session_id, track_id, kind, attempts, not_before FROM processing_job
            WHERE track_id = :track AND parked_at IS NULL ORDER BY order_key, id LIMIT 1
            """, Map.of("track", trackId.value()), (rs, i) -> rs.getTimestamp("not_before").toInstant().isAfter(now) ? null
                : new Job(rs.getLong("id"), new SessionId(rs.getObject("session_id", UUID.class)), trackId,
                    Kind.valueOf(rs.getString("kind")), rs.getInt("attempts")))
            .stream().filter(java.util.Objects::nonNull).findFirst();
    }

    @Override
    public void complete(Job job) {
        jdbc.update("DELETE FROM processing_job WHERE id = :id", Map.of("id", job.id()));
    }

    @Override
    public void retry(Job job, Instant notBefore) {
        jdbc.update("UPDATE processing_job SET attempts = attempts + 1, not_before = :at WHERE id = :id",
            Map.of("id", job.id(), "at", Timestamp.from(notBefore)));
    }

    @Override
    public void park(Job job, Instant now) {
        Map<String, Object> params = new HashMap<>();
        params.put("id", job.id());
        params.put("at", Timestamp.from(now));
        jdbc.update("UPDATE processing_job SET attempts = attempts + 1, parked_at = :at WHERE id = :id", params);
    }

    /** Clau del lock: els 64 bits de l'UUID de la pista plegats. */
    static long lockKey(TrackId trackId) {
        UUID id = trackId.value();
        return id.getMostSignificantBits() ^ id.getLeastSignificantBits();
    }
}
