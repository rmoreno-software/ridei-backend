package com.ridei.circuits.infrastructure.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ridei.circuits.domain.exception.ConcurrentCatalogModificationException;
import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeEntry;
import com.ridei.circuits.domain.model.CatalogChangeType;
import com.ridei.circuits.domain.model.LayoutId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;

import lombok.AllArgsConstructor;

/**
 * Registre de canvis del catàleg (C§1.4) amb l'ordre del pla D2: {@code pg_advisory_xact_lock}
 * abans de {@code nextval}, mantingut fins al commit. Així una transacció no pot agafar un
 * {@code seq} fins que l'anterior ha fet commit, i un lector que ha vist el {@code seq} N mai no
 * veurà després una entrada amb un {@code seq} menor.
 *
 * <p>El lock és reentrant dins de la transacció: el cas d'ús el pren al començament i
 * {@link #append} el torna a demanar sense efecte. Un interbloqueig o un timeout de lock es
 * tradueix a {@link ConcurrentCatalogModificationException} (409), mai a un 500.
 */
@Component
@AllArgsConstructor
public class CatalogChangeLogAdapter implements CatalogChangeLogPort {

    /** Clau del lock consultiu del registre ("ridei-cc"); la de {@code lockArea} és un altre espai. */
    static final long CHANGE_LOG_LOCK_KEY = 0x7269646569_6363L;
    static final String LOCK_TIMEOUT = "10s";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockChangeLog() {
        try {
            jdbc.getJdbcTemplate().execute("SET LOCAL lock_timeout = '" + LOCK_TIMEOUT + "'");
            jdbc.getJdbcTemplate().queryForObject("SELECT 1 FROM pg_advisory_xact_lock(?)", Integer.class, CHANGE_LOG_LOCK_KEY);
        } catch (PessimisticLockingFailureException ex) {
            throw new ConcurrentCatalogModificationException("The catalog change log is busy", ex);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(List<CatalogChange> changes) {
        if (changes.isEmpty()) return;
        lockChangeLog();
        String sql = """
            INSERT INTO catalog_change (seq, type, venue_id, track_id, layout_id, target_venue_id,
                                        target_track_id, target_layout_id, occurred_at)
            VALUES (nextval('catalog_change_seq'), :type, :venueId, :trackId, :layoutId, :targetVenueId,
                    :targetTrackId, :targetLayoutId, :occurredAt)
            """;
        MapSqlParameterSource[] batch = changes.stream().map(change -> new MapSqlParameterSource()
                .addValue("type", change.type().name())
                .addValue("venueId", change.venueId() != null ? change.venueId().value() : null)
                .addValue("trackId", change.trackId() != null ? change.trackId().value() : null)
                .addValue("layoutId", change.layoutId() != null ? change.layoutId().value() : null)
                .addValue("targetVenueId", change.targetVenueId() != null ? change.targetVenueId().value() : null)
                .addValue("targetTrackId", change.targetTrackId() != null ? change.targetTrackId().value() : null)
                .addValue("targetLayoutId", change.targetLayoutId() != null ? change.targetLayoutId().value() : null)
                .addValue("occurredAt", Timestamp.from(change.occurredAt())))
            .toArray(MapSqlParameterSource[]::new);
        try {
            jdbc.batchUpdate(sql, batch);
        } catch (PessimisticLockingFailureException ex) {
            throw new ConcurrentCatalogModificationException("The catalog change log is busy", ex);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogChangeEntry> read(long after, int limit) {
        String sql = """
            SELECT seq, type, venue_id, track_id, layout_id, target_venue_id, target_track_id,
                   target_layout_id, occurred_at
            FROM catalog_change
            WHERE seq > :after
            ORDER BY seq
            LIMIT :limit
            """;
        return jdbc.query(sql, new MapSqlParameterSource("after", after).addValue("limit", limit), this::entry);
    }

    private CatalogChangeEntry entry(ResultSet rs, int row) throws SQLException {
        UUID venue = rs.getObject("venue_id", UUID.class);
        UUID track = rs.getObject("track_id", UUID.class);
        UUID layout = rs.getObject("layout_id", UUID.class);
        UUID targetVenue = rs.getObject("target_venue_id", UUID.class);
        UUID targetTrack = rs.getObject("target_track_id", UUID.class);
        UUID targetLayout = rs.getObject("target_layout_id", UUID.class);
        return new CatalogChangeEntry(rs.getLong("seq"), new CatalogChange(
            CatalogChangeType.valueOf(rs.getString("type")),
            venue != null ? new VenueId(venue) : null,
            track != null ? new TrackId(track) : null,
            layout != null ? new LayoutId(layout) : null,
            targetVenue != null ? new VenueId(targetVenue) : null,
            targetTrack != null ? new TrackId(targetTrack) : null,
            targetLayout != null ? new LayoutId(targetLayout) : null,
            rs.getTimestamp("occurred_at").toInstant()));
    }
}
