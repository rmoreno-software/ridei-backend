package com.ridei.circuits.application.port.in;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;

/** Girar la porta (C§1.2, R88). */
public interface FlipGateUseCase {

    Venue flipGate(VenueId venueId, TrackId trackId);
}
