package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.List;

import com.ridei.sessions.application.port.in.GateMarkUseCase;

import jakarta.validation.constraints.NotNull;

/**
 * "Marcar porta aquí" (R58, R88).
 *
 * @param orientation {@code MAJORITY}: l'orienta el backend pel sentit majoritari; {@code AS_SENT}:
 *                    ve orientada pel pilot, només si no hi ha sentit majoritari
 */
public record MarkGateRequestDTO(List<PointDTO> line, @NotNull(message = "orientation is required") GateMarkUseCase.Orientation orientation) {}
