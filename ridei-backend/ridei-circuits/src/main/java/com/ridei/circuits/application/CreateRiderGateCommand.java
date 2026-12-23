package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.GateLine;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** Petició interna de sessions per crear la porta d'un pilot (C§1.6). */
public record CreateRiderGateCommand(VenueId venueId, TrackId trackId, GateLine line) {
}
