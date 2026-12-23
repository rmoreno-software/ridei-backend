package com.ridei.circuits.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Element de la cua de revisió del catàleg (C§1.3). {@code required} només a
 * {@code PERIMETER_PENDING}; {@code track*} i {@code gate} només a {@code GATE_PENDING}.
 */
public record ReviewItem(
    Kind kind,
    VenueId venueId,
    VenueName venueName,
    TrackId trackId,
    TrackName trackName,
    Boolean required,
    Instant since,
    TrackGate gate
) {

    public enum Kind { PERIMETER_PENDING, GATE_PENDING }

    /**
     * Ordre de la cua: primer els perímetres (els necessaris abans que els opcionals), després les
     * portes; dins de cada grup, els més antics primer. La consulta nativa fa el mateix.
     */
    public static final Comparator<ReviewItem> QUEUE_ORDER = Comparator
        .comparing(ReviewItem::kind)
        .thenComparing(item -> !Boolean.TRUE.equals(item.required()))
        .thenComparing(ReviewItem::since)
        .thenComparing(item -> item.venueId().value().toString())
        .thenComparing(item -> item.trackId() == null ? "" : item.trackId().value().toString());

    /**
     * Els elements pendents d'un recinte actiu: el perímetre si no en té (R4; {@code required} si
     * té alguna pista {@code TRAIL_NETWORK}) i cada porta activa {@code PENDING_REVIEW} (R9). Des de
     * quan: la creació del recinte i la de la porta.
     */
    public static List<ReviewItem> pendingOf(Venue venue) {
        List<ReviewItem> items = new ArrayList<>();
        if (!venue.isActive()) return items;
        if (venue.getPerimeter() == null) {
            items.add(new ReviewItem(Kind.PERIMETER_PENDING, venue.getId(), venue.getName(), null, null,
                venue.perimeterRequired(), venue.getCreatedAt(), null));
        }
        for (Track track : venue.activeTracks()) {
            track.gate().filter(gate -> gate.getStatus() == GateStatus.PENDING_REVIEW).ifPresent(gate ->
                items.add(new ReviewItem(Kind.GATE_PENDING, venue.getId(), venue.getName(), track.getId(), track.getName(),
                    null, gate.getCreatedAt(), gate)));
        }
        return items;
    }
}
