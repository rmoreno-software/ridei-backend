package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.ridei.sessions.domain.model.EngineHoursContribution;
import com.ridei.sessions.domain.model.EngineHoursOrigin;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;

@Component
class EngineHoursPersistenceAdapter implements EngineHoursRepositoryPort {

    private final NamedParameterJdbcTemplate jdbc;
    private final JpaFlush jpa;

    EngineHoursPersistenceAdapter(NamedParameterJdbcTemplate jdbc, JpaFlush jpa) {
        this.jdbc = jdbc;
        this.jpa = jpa;
    }

    @Override
    public void save(EngineHoursContribution c) {
        jpa.flush();
        jdbc.update("""
            INSERT INTO engine_hours_contribution (session_id, rider_id, motorbike_id, motorbike_name, session_started_at, millis, origin)
            VALUES (:session, :rider, :motorbike, :name, :startedAt, :millis, :origin)
            ON CONFLICT (session_id) DO UPDATE SET rider_id = EXCLUDED.rider_id, motorbike_id = EXCLUDED.motorbike_id,
                motorbike_name = EXCLUDED.motorbike_name, session_started_at = EXCLUDED.session_started_at,
                millis = EXCLUDED.millis, origin = EXCLUDED.origin
            """, Map.of("session", c.sessionId().value(), "rider", c.riderId().value(), "motorbike", c.motorbikeId().value(),
                "name", c.motorbikeName(), "startedAt", Timestamp.from(c.sessionStartedAt()), "millis", c.millis(),
                "origin", c.origin().name()));
    }

    @Override
    public void deleteBySession(SessionId sessionId) {
        jdbc.update("DELETE FROM engine_hours_contribution WHERE session_id = :session", Map.of("session", sessionId.value()));
    }

    @Override
    public List<EngineHoursContribution> findByRider(RiderId riderId) {
        return jdbc.query("SELECT * FROM engine_hours_contribution WHERE rider_id = :rider ORDER BY session_started_at",
            Map.of("rider", riderId.value()),
            (rs, i) -> new EngineHoursContribution(new SessionId(rs.getObject("session_id", UUID.class)),
                new RiderId(rs.getObject("rider_id", UUID.class)), MotorbikeId.of(rs.getObject("motorbike_id", UUID.class).toString()),
                rs.getString("motorbike_name"), rs.getTimestamp("session_started_at").toInstant(), rs.getLong("millis"),
                EngineHoursOrigin.valueOf(rs.getString("origin"))));
    }

    @Override
    public List<SessionId> findSessionsWithout() {
        return jdbc.query("""
            SELECT s.id FROM riding_session s
            WHERE NOT EXISTS (SELECT 1 FROM engine_hours_contribution c WHERE c.session_id = s.id)
            ORDER BY s.started_at
            """, Map.of(), (rs, i) -> new SessionId(rs.getObject("id", UUID.class)));
    }
}
