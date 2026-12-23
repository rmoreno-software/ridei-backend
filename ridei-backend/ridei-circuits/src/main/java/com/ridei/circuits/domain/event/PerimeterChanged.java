package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.VenueId;

/** Perímetre nou o canviat (R4, R91). Els efectes sobre paddock, àrees i porta són esdeveniments propis. */
public record PerimeterChanged(VenueId venueId, Instant occurredAt) implements DomainEvent {
}
