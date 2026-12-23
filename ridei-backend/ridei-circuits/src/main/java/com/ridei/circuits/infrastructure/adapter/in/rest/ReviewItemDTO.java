package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ridei.circuits.domain.model.ReviewItem;

/** Element de la cua de revisió (C§1.3), amb el mateix format que la de sessions. */
public record ReviewItemDTO(
    ReviewItem.Kind kind,
    UUID venueId,
    String venueName,
    UUID trackId,
    String trackName,
    Boolean required,
    Instant since,
    @JsonInclude(JsonInclude.Include.NON_NULL) GateDTO gate
) {

    public static ReviewItemDTO fromDomain(ReviewItem item) {
        return new ReviewItemDTO(
            item.kind(),
            item.venueId().value(),
            item.venueName().value(),
            item.trackId() != null ? item.trackId().value() : null,
            item.trackName() != null ? item.trackName().value() : null,
            item.required(),
            item.since(),
            item.gate() != null ? GateDTO.fromDomain(item.gate()) : null);
    }
}
