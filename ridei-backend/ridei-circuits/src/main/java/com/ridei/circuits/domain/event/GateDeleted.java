package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.SiteElementId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** L'administrador ha esborrat la porta (R60). */
public record GateDeleted(VenueId venueId, TrackId trackId, SiteElementId gateId, Instant occurredAt) implements DomainEvent {
}
