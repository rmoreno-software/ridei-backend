package com.ridei.circuits.domain.event;

import java.time.Instant;

import com.ridei.circuits.domain.model.LayoutId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

/**
 * El layout {@code source} (de {@code sourceTrack}, en {@code sourceVenue}) es un duplicado de
 * {@code target}, que pertenece a {@code targetTrack} (en {@code targetVenue}).
 */
public record LayoutMerged(
    LayoutId source,
    LayoutId target,
    TrackId targetTrack,
    Instant occurredAt,
    VenueId sourceVenue,
    TrackId sourceTrack,
    VenueId targetVenue
) implements DomainEvent {
}
