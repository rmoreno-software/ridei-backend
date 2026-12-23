package com.ridei.sessions.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Recinte del catàleg tal com el necessita el processament (C§1.1, pla §0.8 i D11): pin,
 * perímetre, paddock i pistes amb la seva àrea, porta i traçats. El llegeix {@code SiteCatalogPort}.
 *
 * @param perimeter {@code null} si el recinte no en té
 * @param paddock   {@code null} si el recinte no en té
 */
public record SiteVenue(VenueRef ref, GeoPoint pin, Polygon perimeter, Polygon paddock, List<SiteTrack> tracks) {

    public SiteVenue {
        if (ref == null || pin == null) throw new IllegalArgumentException("Venue and pin are required");
        tracks = tracks == null ? List.of() : List.copyOf(tracks);
    }

    public VenueId id() {
        return ref.id();
    }

    public Optional<SiteTrack> track(TrackId trackId) {
        return tracks.stream().filter(t -> t.ref().id().equals(trackId)).findFirst();
    }

    public Optional<SiteTrack> trackOfLayout(LayoutId layoutId) {
        return tracks.stream().filter(t -> t.layout(layoutId).isPresent()).findFirst();
    }

    /**
     * @param area                  {@code null} si la pista no en té
     * @param gate                  {@code null} si la pista no té porta activa
     * @param gateProposalsDisabled l'administrador ha desactivat les propostes de porta
     */
    public record SiteTrack(TrackRef ref, Polygon area, SiteGate gate, boolean gateProposalsDisabled, List<SiteLayout> layouts) {
        public SiteTrack {
            if (ref == null) throw new IllegalArgumentException("Track is required");
            layouts = layouts == null ? List.of() : List.copyOf(layouts);
        }

        public Optional<SiteLayout> layout(LayoutId layoutId) {
            return layouts.stream().filter(l -> l.id().equals(layoutId)).findFirst();
        }

        public boolean isTrailNetwork() {
            return ref.isTrailNetwork();
        }
    }

    /** Porta activa d'una pista de xarxa: id, línia ({@code [esquerra, dreta]} en el sentit de la porta) i estat. */
    public record SiteGate(UUID id, Gate line, GateStatus status) {
        public SiteGate {
            if (id == null || line == null || status == null) throw new IllegalArgumentException("Gate id, line and status are required");
        }
    }

    /** @param geometry {@code null} si el traçat no té meta o dibuix: no és cronometrable (R86) */
    public record SiteLayout(LayoutId id, String name, boolean isDefault, TrackGeometry geometry) {
        public SiteLayout {
            if (id == null || name == null || name.isBlank()) throw new IllegalArgumentException("Layout id and name are required");
        }

        public boolean timeable() {
            return geometry != null;
        }
    }
}
