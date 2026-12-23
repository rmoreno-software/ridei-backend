package com.ridei.circuits.application.port.in;

import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;

/** Esborrar el paddock (C§1.2). Sense paddock, no canvia res. */
public interface RemovePaddockUseCase {

    Venue removePaddock(VenueId venueId);
}
