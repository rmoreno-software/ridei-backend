package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** Petició de {@code DELETE …/gate} (C§1.2). */
public record DeleteGateCommand(VenueId venueId, TrackId trackId, boolean disableProposals) {
}
