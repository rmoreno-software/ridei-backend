package com.ridei.sessions.domain.model;

import java.util.List;
import java.util.Optional;

/** Complejo del catálogo con sus pistas y trazados activos, sin geometría. */
public record CatalogVenue(VenueId id, String name, List<Track> tracks) {

    public CatalogVenue {
        if (id == null) throw new IllegalArgumentException("Venue id is required");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Venue name is required");
        tracks = tracks == null ? List.of() : List.copyOf(tracks);
    }

    /**
     * @param id         {@code null} només en dades anteriors a sesiones-enduro
     * @param discipline la del catálogo (ROAD_RACING, KARTING…), tal cual
     * @param type       absent: circuit tancat (C§2.5)
     */
    public record Track(TrackId id, String name, String discipline, TrackType type, List<Layout> layouts) {
        public Track {
            layouts = layouts == null ? List.of() : List.copyOf(layouts);
            if (type == null) type = TrackType.CLOSED_CIRCUIT;
        }

        public Track(String name, String discipline, List<Layout> layouts) {
            this(null, name, discipline, TrackType.CLOSED_CIRCUIT, layouts);
        }

        public boolean isTrailNetwork() {
            return type == TrackType.TRAIL_NETWORK;
        }

        /** {@code null} sense id (dades antigues). */
        public TrackRef ref() {
            return id == null ? null : new TrackRef(id, name, discipline, type);
        }

        public Optional<Layout> defaultLayout() {
            return layouts.stream().filter(Layout::isDefault).findFirst()
                .or(() -> layouts.size() == 1 ? Optional.of(layouts.get(0)) : Optional.empty());
        }
    }

    public record Layout(LayoutId id, String name, boolean isDefault) {
        public Layout {
            if (id == null) throw new IllegalArgumentException("Layout id is required");
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Layout name is required");
        }
    }

    public Optional<Track> track(TrackId trackId) {
        return tracks.stream().filter(t -> trackId.equals(t.id())).findFirst();
    }

    /** La pista que conté el traçat. */
    public Optional<Track> trackOfLayout(LayoutId layoutId) {
        return tracks.stream().filter(t -> t.layouts().stream().anyMatch(l -> l.id().equals(layoutId))).findFirst();
    }

    public VenueRef ref() {
        return new VenueRef(id, name);
    }

    public Optional<LayoutRef> layout(LayoutId layoutId) {
        for (Track track : tracks) {
            for (Layout layout : track.layouts()) {
                if (layout.id().equals(layoutId)) return Optional.of(ref(track, layout));
            }
        }
        return Optional.empty();
    }

    public LayoutRef ref(Track track, Layout layout) {
        return new LayoutRef(id, name, track.name(), layout.id(), layout.name());
    }
}
