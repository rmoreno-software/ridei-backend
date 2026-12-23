package com.ridei.circuits.infrastructure.adapter.in.rest;

import jakarta.validation.constraints.NotNull;

/** Petició de {@code PUT …/gate-proposals} (C§1.2). */
public record GateProposalsRequestDTO(@NotNull(message = "disabled is required") Boolean disabled) {
}
