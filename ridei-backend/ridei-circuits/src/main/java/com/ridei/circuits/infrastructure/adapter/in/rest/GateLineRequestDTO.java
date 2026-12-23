package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Petició de porta (C§1.2, C§1.6): {@code [esquerra, dreta]}, de 2 a 100 m (ho valida el domini). */
public record GateLineRequestDTO(
    @NotNull(message = "line is required")
    @Size(min = 2, max = 2, message = "line must have exactly two points")
    List<@Valid @NotNull PathPointDTO> line
) {
}
