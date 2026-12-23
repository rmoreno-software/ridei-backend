package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.SiteElementId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** S'ha recuperat una porta arxivada amb el mateix id (R85). */
public record GateRestored(VenueId venueId, TrackId trackId, SiteElementId gateId, Instant occurredAt) implements DomainEvent {
}
