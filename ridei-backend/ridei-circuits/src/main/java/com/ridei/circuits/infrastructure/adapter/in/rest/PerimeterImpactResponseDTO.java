package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;

import com.ridei.circuits.domain.model.PerimeterImpact;

/** Vista prèvia d'un perímetre (C§1.2, R85). */
public record PerimeterImpactResponseDTO(
    List<AffectedDTO> affected,
    List<RestorableDTO> restorable,
    boolean paddockArchiveNeedsConfirmation
) {

    public record AffectedDTO(PerimeterImpact.Kind kind, UUID id, UUID trackId, PerimeterImpact.Effect effect) {
    }

    public record RestorableDTO(PerimeterImpact.Kind kind, UUID id, UUID trackId, boolean selectedByDefault) {
    }

    public static PerimeterImpactResponseDTO fromDomain(PerimeterImpact impact) {
        return new PerimeterImpactResponseDTO(
            impact.affected().stream().map(item -> new AffectedDTO(item.kind(), item.id().value(),
                item.trackId() != null ? item.trackId().value() : null, item.effect())).toList(),
            impact.restorable().stream().map(item -> new RestorableDTO(item.kind(), item.id().value(),
                item.trackId() != null ? item.trackId().value() : null, item.selectedByDefault())).toList(),
            impact.paddockArchiveNeedsConfirmation());
    }
}
