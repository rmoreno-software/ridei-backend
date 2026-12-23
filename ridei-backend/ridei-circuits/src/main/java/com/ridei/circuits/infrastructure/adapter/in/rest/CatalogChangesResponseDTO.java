package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ridei.circuits.application.CatalogChanges;
import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeEntry;
import com.ridei.circuits.domain.model.CatalogChangeType;

/** Registre de canvis del catàleg (C§1.4). {@code target} només a les entrades {@code *_MERGED}. */
public record CatalogChangesResponseDTO(List<ChangeDTO> changes, long lastSeq) {

    public record ChangeDTO(long seq, CatalogChangeType type, UUID venueId, UUID trackId, UUID layoutId,
                            TargetDTO target, Instant occurredAt) {
    }

    public record TargetDTO(UUID venueId, UUID trackId, UUID layoutId) {
    }

    public static CatalogChangesResponseDTO fromDomain(CatalogChanges changes) {
        return new CatalogChangesResponseDTO(changes.changes().stream().map(CatalogChangesResponseDTO::change).toList(),
            changes.lastSeq());
    }

    private static ChangeDTO change(CatalogChangeEntry entry) {
        CatalogChange c = entry.change();
        boolean merged = c.targetVenueId() != null || c.targetTrackId() != null || c.targetLayoutId() != null;
        TargetDTO target = merged ? new TargetDTO(
            c.targetVenueId() != null ? c.targetVenueId().value() : null,
            c.targetTrackId() != null ? c.targetTrackId().value() : null,
            c.targetLayoutId() != null ? c.targetLayoutId().value() : null) : null;
        return new ChangeDTO(entry.seq(), c.type(),
            c.venueId() != null ? c.venueId().value() : null,
            c.trackId() != null ? c.trackId().value() : null,
            c.layoutId() != null ? c.layoutId().value() : null,
            target, c.occurredAt());
    }
}
