package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** Petició de {@code PUT …/tracks/{trackId}/area} (C§1.2). */
public record SetTrackAreaCommand(VenueId venueId, TrackId trackId, GeoPolygon polygon) {
}
