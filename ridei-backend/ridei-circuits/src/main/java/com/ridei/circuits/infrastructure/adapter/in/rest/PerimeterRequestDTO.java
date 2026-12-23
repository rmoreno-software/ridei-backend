package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;

import com.ridei.circuits.domain.model.PerimeterImpact;
import com.ridei.circuits.domain.model.SiteElementId;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Petició de {@code PUT …/perimeter} (C§1.2). {@code confirmPaddockArchive} i {@code restore} són opcionals. */
public record PerimeterRequestDTO(
    @NotNull(message = "polygon is required")
    @Size(min = 3, max = 500, message = "polygon must have between 3 and 500 points")
    List<@Valid @NotNull PathPointDTO> polygon,
    Boolean confirmPaddockArchive,
    List<@Valid @NotNull RestoreRefDTO> restore
) {

    public record RestoreRefDTO(
        @NotNull(message = "restore kind is required") PerimeterImpact.Kind kind,
        @NotNull(message = "restore id is required") UUID id
    ) {
        PerimeterImpact.RestoreRef toDomain() {
            return new PerimeterImpact.RestoreRef(kind, new SiteElementId(id));
        }
    }

    boolean confirmed() {
        return Boolean.TRUE.equals(confirmPaddockArchive);
    }

    List<PerimeterImpact.RestoreRef> restoreRefs() {
        return restore == null ? List.of() : restore.stream().map(RestoreRefDTO::toDomain).toList();
    }
}
