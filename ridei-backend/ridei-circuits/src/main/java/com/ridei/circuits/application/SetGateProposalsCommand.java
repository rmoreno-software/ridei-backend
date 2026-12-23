package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** Petició de {@code PUT …/gate-proposals} (C§1.2). */
public record SetGateProposalsCommand(VenueId venueId, TrackId trackId, boolean disabled) {
}
