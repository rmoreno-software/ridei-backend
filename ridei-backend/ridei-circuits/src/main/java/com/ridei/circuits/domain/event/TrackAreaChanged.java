package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** Àrea de pista nova, canviada, retallada, arxivada, recuperada o esborrada (R56, R85). */
public record TrackAreaChanged(VenueId venueId, TrackId trackId, Instant occurredAt) implements DomainEvent {
}
