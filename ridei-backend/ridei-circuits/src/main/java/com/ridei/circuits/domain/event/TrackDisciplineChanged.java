package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/** L'administrador ha canviat la disciplina d'una pista (I12): el tipus no canvia. */
public record TrackDisciplineChanged(VenueId venueId, TrackId trackId, Instant occurredAt) implements DomainEvent {
}
