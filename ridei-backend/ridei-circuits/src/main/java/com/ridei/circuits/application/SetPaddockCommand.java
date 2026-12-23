package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.VenueId;

/** Petició de {@code PUT …/paddock} (C§1.2). */
public record SetPaddockCommand(VenueId venueId, GeoPolygon polygon) {
}
