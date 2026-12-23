package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.VenueId;

/** Paddock nou, canviat, retallat, arxivat, recuperat o esborrat (R5, R61, R85). */
public record PaddockChanged(VenueId venueId, Instant occurredAt) implements DomainEvent {
}
