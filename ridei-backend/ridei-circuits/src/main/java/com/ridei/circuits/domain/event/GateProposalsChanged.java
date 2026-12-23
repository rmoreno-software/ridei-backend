package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** "No proposar-ne cap més" activat o desactivat (R58, R60, C§1.2 gate-proposals). */
public record GateProposalsChanged(VenueId venueId, TrackId trackId, boolean disabled, Instant occurredAt) implements DomainEvent {
}
