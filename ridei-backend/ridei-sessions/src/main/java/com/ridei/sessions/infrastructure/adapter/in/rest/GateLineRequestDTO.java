package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.List;

/**
 * {@code gate-proposal/confirm} (cos opcional: sense {@code line}, la proposta tal qual) i
 * {@code gate-marks/preview} (la línia en qualsevol ordre).
 */
public record GateLineRequestDTO(List<PointDTO> line) {}
