package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.SiteElementId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** L'administrador ha mogut la porta (R59): queda VERIFIED. */
public record GateMoved(VenueId venueId, TrackId trackId, SiteElementId gateId, Instant occurredAt) implements DomainEvent {
}
