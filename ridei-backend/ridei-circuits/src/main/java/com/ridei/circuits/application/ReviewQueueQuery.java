package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.PageRequest;
import com.ridei.circuits.domain.model.VenueId;

/** Filtres de la cua de revisió (C§1.3). {@code venueId} és opcional. */
public record ReviewQueueQuery(VenueId venueId, boolean includeOptional, PageRequest page) {
}
