package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.GateLine;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** Petició de {@code PUT …/gate} (C§1.2). */
public record PlaceGateCommand(VenueId venueId, TrackId trackId, GateLine line) {
}
