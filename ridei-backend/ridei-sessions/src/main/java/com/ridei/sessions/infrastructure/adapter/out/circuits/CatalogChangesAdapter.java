package com.ridei.sessions.infrastructure.adapter.out.circuits;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.domain.model.CatalogChange;
import com.ridei.sessions.domain.model.CatalogChangeType;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.CatalogChangesPort;
import com.ridei.sessions.infrastructure.adapter.out.http.AuthorizationSupplier;
import com.ridei.sessions.infrastructure.adapter.out.http.UpstreamUnauthorizedException;

/**
 * {@code GET /api/v1/circuits/internal/catalog-changes} (C§1.4), sempre amb el token de servei.
 * Un tipus que sessions no coneix es deixa passar (el cursor avança igualment).
 */
public class CatalogChangesAdapter implements CatalogChangesPort {

    private final RestClient circuits;
    private final AuthorizationSupplier authorization;

    public CatalogChangesAdapter(RestClient circuits, AuthorizationSupplier authorization) {
        this.circuits = circuits;
        this.authorization = authorization;
    }

    @Override
    public Batch read(long after, int limit) {
        Page page;
        try {
            page = circuits.get()
                .uri(b -> b.path("/api/v1/circuits/internal/catalog-changes").queryParam("after", after).queryParam("limit", limit).build())
                .header(HttpHeaders.AUTHORIZATION, authorization.authorizationHeader())
                .retrieve()
                .body(Page.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED && authorization.forwardsRiderToken()) throw new UpstreamUnauthorizedException();
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        } catch (RestClientException e) {
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        }
        if (page == null || page.changes() == null) return new Batch(List.of(), after);
        List<CatalogChange> changes = page.changes().stream().map(Entry::toDomain).filter(c -> c != null).toList();
        return new Batch(changes, Math.max(after, page.lastSeq()));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Page(List<Entry> changes, long lastSeq) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Entry(long seq, String type, UUID venueId, UUID trackId, UUID layoutId, Target target, String occurredAt) {
        CatalogChange toDomain() {
            CatalogChangeType known;
            try {
                known = CatalogChangeType.valueOf(type);
            } catch (IllegalArgumentException | NullPointerException e) {
                return null;
            }
            CatalogChange.Target merged = target == null || target.venueId() == null ? null
                : new CatalogChange.Target(VenueId.of(target.venueId()), target.trackId() == null ? null : TrackId.of(target.trackId()),
                    target.layoutId() == null ? null : LayoutId.of(target.layoutId()));
            return new CatalogChange(seq, known, venueId == null ? null : VenueId.of(venueId), trackId == null ? null : TrackId.of(trackId),
                layoutId == null ? null : LayoutId.of(layoutId), merged, occurredAt == null ? null : Instant.parse(occurredAt));
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Target(UUID venueId, UUID trackId, UUID layoutId) {}
}
