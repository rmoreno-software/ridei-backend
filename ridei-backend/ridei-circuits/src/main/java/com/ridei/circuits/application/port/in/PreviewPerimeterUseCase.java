package com.ridei.circuits.application.port.in;

import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.PerimeterImpact;
import com.ridei.circuits.domain.model.VenueId;

/** Impacte d'un perímetre (C§1.2, R85). No desa res. */
public interface PreviewPerimeterUseCase {

    PerimeterImpact preview(VenueId venueId, GeoPolygon polygon);
}
