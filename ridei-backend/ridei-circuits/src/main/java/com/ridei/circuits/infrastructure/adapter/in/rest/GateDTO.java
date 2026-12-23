package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;

import com.ridei.circuits.domain.model.GateStatus;
import com.ridei.circuits.domain.model.TrackGate;

/** Porta d'una pista (C§2.2): {@code line} és {@code [esquerra, dreta]} mirant en el sentit de la porta. */
public record GateDTO(UUID id, List<PathPointDTO> line, GateStatus status) {

    public static GateDTO fromDomain(TrackGate gate) {
        return new GateDTO(gate.getId().value(),
            List.of(PathPointDTO.fromDomain(gate.getLine().left()), PathPointDTO.fromDomain(gate.getLine().right())),
            gate.getStatus());
    }
}
