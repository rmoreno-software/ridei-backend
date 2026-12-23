package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.port.out.NoticeRepositoryPort;

@Component
class NoticePersistenceAdapter implements NoticeRepositoryPort {

    private final NamedParameterJdbcTemplate jdbc;

    NoticePersistenceAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(Notice notice) {
        Map<String, Object> params = new HashMap<>();
        params.put("id", notice.id());
        params.put("rider", notice.riderId().value());
        params.put("type", notice.type().name());
        params.put("sessions", notice.sessionIds().stream().map(s -> s.value().toString()).collect(Collectors.joining(",", "{", "}")));
        params.put("layout", notice.layoutId() != null ? notice.layoutId().value() : null);
        params.put("createdAt", Timestamp.from(notice.createdAt()));
        params.put("ackAt", notice.acknowledgedAt() != null ? Timestamp.from(notice.acknowledgedAt()) : null);
        jdbc.update("""
            INSERT INTO rider_notice (id, rider_id, type, session_ids, layout_id, created_at, acknowledged_at)
            VALUES (:id, :rider, :type, CAST(:sessions AS uuid[]), :layout, :createdAt, :ackAt)
            ON CONFLICT (id) DO UPDATE SET session_ids = EXCLUDED.session_ids, acknowledged_at = EXCLUDED.acknowledged_at
            """, params);
    }

    @Override
    public Optional<Notice> findById(UUID id) {
        return jdbc.query("SELECT * FROM rider_notice WHERE id = :id", Map.of("id", id), NoticePersistenceAdapter::map).stream().findFirst();
    }

    @Override
    public List<Notice> findUnreadByRider(RiderId riderId) {
        return jdbc.query("SELECT * FROM rider_notice WHERE rider_id = :rider AND acknowledged_at IS NULL ORDER BY created_at DESC",
            Map.of("rider", riderId.value()), NoticePersistenceAdapter::map);
    }

    @Override
    public Optional<Notice> findLayoutsAvailable(RiderId riderId, LayoutId layoutId) {
        return jdbc.query("SELECT * FROM rider_notice WHERE rider_id = :rider AND layout_id = :layout AND type = 'LAYOUTS_AVAILABLE'",
            Map.of("rider", riderId.value(), "layout", layoutId.value()), NoticePersistenceAdapter::map).stream().findFirst();
    }

    private static Notice map(ResultSet rs, int row) throws SQLException {
        Object[] ids = (Object[]) rs.getArray("session_ids").getArray();
        UUID layout = rs.getObject("layout_id", UUID.class);
        Timestamp ack = rs.getTimestamp("acknowledged_at");
        return new Notice(rs.getObject("id", UUID.class), new RiderId(rs.getObject("rider_id", UUID.class)),
            NoticeType.valueOf(rs.getString("type")),
            Arrays.stream(ids).map(o -> new SessionId(o instanceof UUID u ? u : UUID.fromString(o.toString()))).toList(),
            layout != null ? LayoutId.of(layout.toString()) : null, rs.getTimestamp("created_at").toInstant(),
            ack != null ? ack.toInstant() : null);
    }
}
