package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.LayoutId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** S'ha afegit o canviat la meta o el dibuix d'un traçat (R93). */
public record LayoutGeometryChanged(VenueId venueId, TrackId trackId, LayoutId layoutId, Instant occurredAt) implements DomainEvent {
}
