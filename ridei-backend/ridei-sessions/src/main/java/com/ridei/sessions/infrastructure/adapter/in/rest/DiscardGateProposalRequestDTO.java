package com.ridei.sessions.infrastructure.adapter.in.rest;

import com.ridei.sessions.domain.model.GateDiscardReason;

import jakarta.validation.constraints.NotNull;

/** "No és la sortida" o "ara no" (R57). */
public record DiscardGateProposalRequestDTO(@NotNull(message = "reason is required") GateDiscardReason reason) {}
