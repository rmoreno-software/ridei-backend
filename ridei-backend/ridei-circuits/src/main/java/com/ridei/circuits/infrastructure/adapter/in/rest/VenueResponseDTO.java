package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ridei.circuits.domain.model.CatalogStatus;
import com.ridei.circuits.domain.model.Venue;

/** Solo incluye los tracks activos; los elementos archivados (R85) no salen (C§1.1). */
public record VenueResponseDTO(
    UUID id,
    String name,
    String countryCode,
    double latitude,
    double longitude,
    String externalPlaceId,
    CatalogStatus status,
    List<TrackResponseDTO> tracks,
    Instant createdAt,
    Instant updatedAt,
    /** Perímetre (R4). {@code null} = pendent. */
    List<PathPointDTO> perimeter,
    /** {@code true} si té alguna pista {@code TRAIL_NETWORK} (R4). */
    boolean perimeterRequired,
    /** Paddock actiu (R5), o {@code null}. */
    AreaDTO paddock
) {
    public static VenueResponseDTO fromDomain(Venue venue) {
        return new VenueResponseDTO(
            venue.getId().value(),
            venue.getName().value(),
            venue.getCountryCode().value(),
            venue.getLocation().latitude(),
            venue.getLocation().longitude(),
            venue.getExternalPlaceId() != null ? venue.getExternalPlaceId().value() : null,
            venue.getStatus(),
            venue.activeTracks().stream().map(TrackResponseDTO::fromDomain).toList(),
            venue.getCreatedAt(),
            venue.getUpdatedAt(),
            PolygonDTOs.points(venue.getPerimeter()),
            venue.perimeterRequired(),
            venue.paddock().map(AreaDTO::fromDomain).orElse(null)
        );
    }
}
