package com.ridei.circuits.domain.model;

import java.time.Instant;
import java.util.Optional;

import com.ridei.circuits.domain.event.DomainEvent;
import com.ridei.circuits.domain.event.GateArchived;
import com.ridei.circuits.domain.event.GateCreated;
import com.ridei.circuits.domain.event.GateDeleted;
import com.ridei.circuits.domain.event.GateFlipped;
import com.ridei.circuits.domain.event.GateMoved;
import com.ridei.circuits.domain.event.GateProposalsChanged;
import com.ridei.circuits.domain.event.GateRestored;
import com.ridei.circuits.domain.event.GateVerified;
import com.ridei.circuits.domain.event.LayoutAdded;
import com.ridei.circuits.domain.event.LayoutGeometryChanged;
import com.ridei.circuits.domain.event.LayoutMerged;
import com.ridei.circuits.domain.event.PaddockChanged;
import com.ridei.circuits.domain.event.PerimeterChanged;
import com.ridei.circuits.domain.event.TrackAreaChanged;
import com.ridei.circuits.domain.event.TrackDisciplineChanged;
import com.ridei.circuits.domain.event.TrackMerged;
import com.ridei.circuits.domain.event.VenueMerged;

/**
 * Entrada del registre de canvis del catàleg (C§1.4), sense {@code seq} (l'assigna la base de
 * dades en ordre de confirmació, pla D2). Els ids són els de l'element afectat; en una fusió, els
 * de l'origen, i {@code target*} els de l'element que es queda.
 */
public record CatalogChange(
    CatalogChangeType type,
    VenueId venueId,
    TrackId trackId,
    LayoutId layoutId,
    VenueId targetVenueId,
    TrackId targetTrackId,
    LayoutId targetLayoutId,
    Instant occurredAt
) {

    public CatalogChange {
        if (type == null || occurredAt == null) throw new IllegalArgumentException("Type and instant are required");
    }

    private static CatalogChange of(CatalogChangeType type, VenueId venue, TrackId track, Instant at) {
        return new CatalogChange(type, venue, track, null, null, null, null, at);
    }

    /**
     * L'entrada que deixa un esdeveniment de domini, si en deixa (C§1.4). {@code VenueProposed} i
     * {@code TrackAdded} no en deixen: un recinte o una pista nous no tenen cap sessió.
     */
    public static Optional<CatalogChange> from(DomainEvent event) {
        CatalogChange change = switch (event) {
            case GateCreated e -> of(CatalogChangeType.GATE_CREATED, e.venueId(), e.trackId(), e.occurredAt());
            case GateMoved e -> of(CatalogChangeType.GATE_MOVED, e.venueId(), e.trackId(), e.occurredAt());
            case GateFlipped e -> of(CatalogChangeType.GATE_FLIPPED, e.venueId(), e.trackId(), e.occurredAt());
            case GateDeleted e -> of(CatalogChangeType.GATE_DELETED, e.venueId(), e.trackId(), e.occurredAt());
            case GateArchived e -> of(CatalogChangeType.GATE_ARCHIVED, e.venueId(), e.trackId(), e.occurredAt());
            case GateRestored e -> of(CatalogChangeType.GATE_RESTORED, e.venueId(), e.trackId(), e.occurredAt());
            case GateVerified e -> of(CatalogChangeType.GATE_VERIFIED, e.venueId(), e.trackId(), e.occurredAt());
            case PerimeterChanged e -> of(CatalogChangeType.PERIMETER_CHANGED, e.venueId(), null, e.occurredAt());
            case GateProposalsChanged e -> of(CatalogChangeType.GATE_PROPOSALS_CHANGED, e.venueId(), e.trackId(), e.occurredAt());
            case TrackDisciplineChanged e -> of(CatalogChangeType.TRACK_DISCIPLINE_CHANGED, e.venueId(), e.trackId(), e.occurredAt());
            case PaddockChanged e -> of(CatalogChangeType.PADDOCK_CHANGED, e.venueId(), null, e.occurredAt());
            case TrackAreaChanged e -> of(CatalogChangeType.TRACK_AREA_CHANGED, e.venueId(), e.trackId(), e.occurredAt());
            case LayoutAdded e -> new CatalogChange(CatalogChangeType.LAYOUT_CREATED, e.venueId(), e.trackId(), e.layoutId(),
                null, null, null, e.occurredAt());
            case LayoutGeometryChanged e -> new CatalogChange(CatalogChangeType.LAYOUT_GEOMETRY_CHANGED, e.venueId(), e.trackId(),
                e.layoutId(), null, null, null, e.occurredAt());
            case LayoutMerged e -> new CatalogChange(CatalogChangeType.LAYOUT_MERGED, e.sourceVenue(), e.sourceTrack(), e.source(),
                e.targetVenue(), e.targetTrack(), e.target(), e.occurredAt());
            case TrackMerged e -> new CatalogChange(CatalogChangeType.TRACK_MERGED, e.sourceVenue(), e.source(), null,
                e.targetVenue(), e.target(), null, e.occurredAt());
            case VenueMerged e -> new CatalogChange(CatalogChangeType.VENUE_MERGED, e.source(), null, null,
                e.target(), null, null, e.occurredAt());
            default -> null;
        };
        return Optional.ofNullable(change);
    }
}
