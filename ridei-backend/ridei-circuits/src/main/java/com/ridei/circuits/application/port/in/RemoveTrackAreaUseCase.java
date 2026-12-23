package com.ridei.circuits.application.port.in;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;

/** Esborrar l'àrea d'una pista (C§1.2). */
public interface RemoveTrackAreaUseCase {

    Venue removeTrackArea(VenueId venueId, TrackId trackId);
}
