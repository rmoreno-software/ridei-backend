package com.ridei.sessions.infrastructure.adapter.out.circuits;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.domain.model.CatalogVenue;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteGate;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.domain.model.TrackGeometry;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.VenueCatalogPort;
import com.ridei.sessions.infrastructure.adapter.out.http.AuthorizationSupplier;
import com.ridei.sessions.infrastructure.adapter.out.http.UpstreamUnauthorizedException;

/**
 * {@code GET /api/v1/circuits/venues/{venueId}}, {@code GET /venues/nearby} y {@code GET /api/v1/circuits/venues?q=} de
 * ridei-circuits, con el token del piloto o con el de servicio según el {@link AuthorizationSupplier}.
 */
public class CircuitsCatalogAdapter implements SiteCatalogPort, VenueCatalogPort {

    private static final int NEARBY_PAGE_SIZE = 100;

    private final RestClient circuits;
    private final AuthorizationSupplier authorization;

    /**
     * @param authorization el token del pilot (peticions seves) o el de servei (segon pla), pla §0bis
     */
    public CircuitsCatalogAdapter(RestClient circuits, AuthorizationSupplier authorization) {
        this.circuits = circuits;
        this.authorization = authorization;
    }

    @Override
    public Optional<SiteVenue> findSite(VenueId venueId) {
        VenueDetail detail = fetchVenue(venueId);
        if (detail == null || detail.venue() == null || detail.venue().id() == null) return Optional.empty();
        return Optional.of(detail.venue().toSite());
    }

    @Override
    public List<SiteVenue> findNearby(GeoPoint center, double radiusKm) {
        SearchPage page;
        try {
            page = circuits.get()
                .uri(b -> b.path("/api/v1/circuits/venues/nearby")
                    .queryParam("lat", center.latitude()).queryParam("lon", center.longitude())
                    .queryParam("radiusKm", radiusKm).queryParam("size", NEARBY_PAGE_SIZE).build())
                .header(HttpHeaders.AUTHORIZATION, authorization.authorizationHeader())
                .retrieve()
                .body(SearchPage.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED && authorization.forwardsRiderToken()) throw new UpstreamUnauthorizedException();
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        } catch (RestClientException e) {
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        }
        if (page == null || page.content() == null) return List.of();
        return page.content().stream()
            .map(SearchItem::venue)
            .filter(v -> v != null && v.id() != null && v.name() != null)
            .map(Venue::toSite)
            .toList();
    }

    /** Catàleg de temps manuals (sense geometria). */
    @Override
    public Optional<CatalogVenue> findVenue(VenueId venueId) {
        VenueDetail detail = fetchVenue(venueId);
        if (detail == null || detail.venue() == null) return Optional.empty();
        return Optional.of(detail.venue().toCatalog());
    }

    @Override
    public List<CatalogVenue> search(String text, int limit) {
        SearchPage page;
        try {
            page = circuits.get()
                .uri(b -> b.path("/api/v1/circuits/venues").queryParam("q", text).queryParam("size", limit).build())
                .header(HttpHeaders.AUTHORIZATION, authorization.authorizationHeader())
                .retrieve()
                .body(SearchPage.class);
        } catch (HttpClientErrorException e) {
            // 400: texto que circuits no acepta (p. ej. demasiado largo); como no encontrar nada.
            if (e.getStatusCode() == HttpStatus.BAD_REQUEST) return List.of();
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED && authorization.forwardsRiderToken()) throw new UpstreamUnauthorizedException();
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        } catch (RestClientException e) {
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        }
        if (page == null || page.content() == null) return List.of();
        return page.content().stream()
            .map(SearchItem::venue)
            .filter(v -> v != null && v.id() != null && v.name() != null)
            .map(Venue::toCatalog)
            .toList();
    }

    /** @return {@code null} si el complejo no existe */
    private VenueDetail fetchVenue(VenueId venueId) {
        try {
            return circuits.get()
                .uri("/api/v1/circuits/venues/{venueId}", venueId.value())
                .header(HttpHeaders.AUTHORIZATION, authorization.authorizationHeader())
                .retrieve()
                .body(VenueDetail.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND || e.getStatusCode() == HttpStatus.BAD_REQUEST) return null;
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED && authorization.forwardsRiderToken()) throw new UpstreamUnauthorizedException();
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        } catch (RestClientException e) {
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        }
    }

    /** {@code null} si el traçat no té meta o dibuix: no és cronometrable (R86). */
    private static TrackGeometry geometry(Layout layout) {
        if (layout.finishLine() == null || layout.finishLine().size() != 2 || layout.path() == null || layout.path().size() < 3) {
            return null;
        }
        try {
            Gate finish = Gate.of(layout.finishLine().get(0).toDomain(), layout.finishLine().get(1).toDomain());
            return TrackGeometry.of(finish, layout.path().stream().map(Point::toDomain).toList());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Polygon polygon(List<Point> points) {
        if (points == null || points.size() < 3) return null;
        return Polygon.of(points.stream().map(Point::toDomain).toList());
    }

    // Solo los campos que usamos de la respuesta de circuits.

    @JsonIgnoreProperties(ignoreUnknown = true)
    record VenueDetail(Venue venue) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchPage(List<SearchItem> content) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchItem(Venue venue) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Venue(UUID id, String name, Double latitude, Double longitude, List<Track> tracks, List<Point> perimeter, Area paddock) {
        SiteVenue toSite() {
            List<SiteTrack> siteTracks = tracks == null ? List.of() : tracks.stream()
                .filter(t -> t.id() != null && t.name() != null && !t.name().isBlank())
                .map(Track::toSite)
                .toList();
            GeoPoint pin = latitude != null && longitude != null ? GeoPoint.of(latitude, longitude) : null;
            return new SiteVenue(new VenueRef(VenueId.of(id), name), pin, polygon(perimeter),
                paddock != null ? polygon(paddock.polygon()) : null, siteTracks);
        }

        CatalogVenue toCatalog() {
            List<CatalogVenue.Track> catalogTracks = tracks == null ? List.of() : tracks.stream()
                .map(t -> new CatalogVenue.Track(t.id() == null ? null : TrackId.of(t.id()), t.name(), t.discipline(),
                    "TRAIL_NETWORK".equals(t.type()) ? TrackType.TRAIL_NETWORK : TrackType.CLOSED_CIRCUIT, t.layouts() == null ? List.of() : t.layouts().stream()
                    .filter(l -> l.id() != null && l.name() != null)
                    .map(l -> new CatalogVenue.Layout(LayoutId.of(l.id()), l.name(), l.isDefault()))
                    .toList()))
                .toList();
            return new CatalogVenue(VenueId.of(id), name, catalogTracks);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Track(UUID id, String name, String discipline, String type, List<Layout> layouts, Area area, GateJson gate,
                 boolean gateProposalsDisabled) {
        SiteTrack toSite() {
            // Tipus absent (circuits sense desplegar): circuit tancat (C§2.5).
            TrackType trackType = "TRAIL_NETWORK".equals(type) ? TrackType.TRAIL_NETWORK : TrackType.CLOSED_CIRCUIT;
            TrackRef ref = new TrackRef(TrackId.of(id), name, discipline, trackType);
            SiteGate siteGate = gate == null || gate.id() == null || gate.line() == null || gate.line().size() != 2 ? null
                : new SiteGate(gate.id(), Gate.of(gate.line().get(0).toDomain(), gate.line().get(1).toDomain()),
                    "VERIFIED".equals(gate.status()) ? GateStatus.VERIFIED : GateStatus.PENDING_REVIEW);
            List<SiteLayout> siteLayouts = layouts == null ? List.of() : layouts.stream()
                .filter(l -> l.id() != null && l.name() != null && !l.name().isBlank())
                .map(l -> new SiteLayout(LayoutId.of(l.id()), l.name(), l.isDefault(), geometry(l)))
                .toList();
            return new SiteTrack(ref, area != null ? polygon(area.polygon()) : null, siteGate, gateProposalsDisabled, siteLayouts);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Area(UUID id, List<Point> polygon) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GateJson(UUID id, List<Point> line, String status) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Layout(UUID id, String name, @JsonProperty("isDefault") boolean isDefault, List<Point> path, List<Point> finishLine) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Point(double latitude, double longitude) {
        GeoPoint toDomain() {
            return GeoPoint.of(latitude, longitude);
        }
    }
}
