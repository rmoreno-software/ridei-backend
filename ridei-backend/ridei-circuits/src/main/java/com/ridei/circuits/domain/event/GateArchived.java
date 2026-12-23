package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.SiteElementId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** Un perímetre nou ha deixat la porta fora i s'ha arxivat (R85). */
public record GateArchived(VenueId venueId, TrackId trackId, SiteElementId gateId, Instant occurredAt) implements DomainEvent {
}
