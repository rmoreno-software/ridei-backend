package com.ridei.circuits.application.port.in;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;

/** Validar la porta pendent (C§1.2, R10). */
public interface VerifyGateUseCase {

    Venue verifyGate(VenueId venueId, TrackId trackId);
}
