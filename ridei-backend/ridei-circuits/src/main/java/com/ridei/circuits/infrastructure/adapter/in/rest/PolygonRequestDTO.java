package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Petició de paddock o àrea de pista (C§1.2). */
public record PolygonRequestDTO(
    @NotNull(message = "polygon is required")
    @Size(min = 3, max = 500, message = "polygon must have between 3 and 500 points")
    List<@Valid @NotNull PathPointDTO> polygon
) {
}
