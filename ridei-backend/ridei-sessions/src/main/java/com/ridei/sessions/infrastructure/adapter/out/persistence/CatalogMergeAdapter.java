package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.ridei.sessions.domain.model.CatalogMerge;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.CatalogMergePort;

/** Taula {@code catalog_merge}: es segueix la cadena fins a l'element que es queda. */
@Component
class CatalogMergeAdapter implements CatalogMergePort {

    /** Protecció davant de cicles; una cadena real no és mai tan llarga. */
    private static final int MAX_CHAIN = 20;

    private final NamedParameterJdbcTemplate jdbc;

    CatalogMergeAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void saveTrackMerge(TrackId source, CatalogMerge target) {
        save("TRACK", source.value(), target);
    }

    @Override
    public void saveLayoutMerge(LayoutId source, CatalogMerge target) {
        save("LAYOUT", source.value(), target);
    }

    private void save(String kind, UUID source, CatalogMerge target) {
        Map<String, Object> params = new HashMap<>();
        params.put("kind", kind);
        params.put("source", source);
        params.put("venue", target.venueId().value());
        params.put("track", target.trackId().value());
        params.put("layout", target.layoutId() != null ? target.layoutId().value() : null);
        jdbc.update("""
            INSERT INTO catalog_merge (kind, source_id, target_venue_id, target_track_id, target_layout_id)
            VALUES (:kind, :source, :venue, :track, :layout)
            ON CONFLICT (kind, source_id) DO UPDATE SET target_venue_id = EXCLUDED.target_venue_id,
                target_track_id = EXCLUDED.target_track_id, target_layout_id = EXCLUDED.target_layout_id
            """, params);
    }

    @Override
    public Optional<CatalogMerge> trackTarget(TrackId trackId) {
        Optional<CatalogMerge> found = Optional.empty();
        UUID current = trackId.value();
        for (int i = 0; i < MAX_CHAIN; i++) {
            Optional<CatalogMerge> next = find("TRACK", current);
            if (next.isEmpty()) break;
            found = next;
            current = next.get().trackId().value();
        }
        return found;
    }

    @Override
    public Optional<CatalogMerge> layoutTarget(LayoutId layoutId) {
        Optional<CatalogMerge> found = Optional.empty();
        UUID current = layoutId.value();
        for (int i = 0; i < MAX_CHAIN; i++) {
            Optional<CatalogMerge> next = find("LAYOUT", current);
            if (next.isEmpty()) break;
            found = next;
            current = next.get().layoutId().value();
        }
        return found;
    }

    private Optional<CatalogMerge> find(String kind, UUID source) {
        return jdbc.query("SELECT * FROM catalog_merge WHERE kind = :kind AND source_id = :source",
            Map.of("kind", kind, "source", source),
            (rs, i) -> {
                UUID layout = rs.getObject("target_layout_id", UUID.class);
                return new CatalogMerge(VenueId.of(rs.getObject("target_venue_id", UUID.class).toString()),
                    TrackId.of(rs.getObject("target_track_id", UUID.class)), layout != null ? LayoutId.of(layout.toString()) : null);
            }).stream().findFirst();
    }
}
