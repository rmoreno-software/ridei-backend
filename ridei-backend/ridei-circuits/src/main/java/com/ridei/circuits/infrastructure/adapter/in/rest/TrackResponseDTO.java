package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;

import com.ridei.circuits.domain.model.CatalogStatus;
import com.ridei.circuits.domain.model.Discipline;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.TrackType;

/** Solo incluye los layouts activos (los {@code MERGED} son detalle interno del catálogo). */
public record TrackResponseDTO(
    UUID id,
    Discipline discipline,
    String name,
    CatalogStatus status,
    /** {@code CLOSED_CIRCUIT} o {@code TRAIL_NETWORK} (R1, C§1.1). */
    TrackType type,
    List<LayoutResponseDTO> layouts,
    /** Àrea activa (R56), o {@code null}. */
    AreaDTO area,
    /** Porta activa (R6), només en {@code TRAIL_NETWORK}, o {@code null}. */
    GateDTO gate,
    /** "No proposar-ne cap més" (R60). Sempre {@code false} en un circuit tancat. */
    boolean gateProposalsDisabled
) {
    public static TrackResponseDTO fromDomain(Track track) {
        return new TrackResponseDTO(
            track.getId().value(),
            track.getDiscipline(),
            track.getName().value(),
            track.getStatus(),
            track.getType(),
            track.activeLayouts().stream().map(LayoutResponseDTO::fromDomain).toList(),
            track.area().map(AreaDTO::fromDomain).orElse(null),
            track.gate().map(GateDTO::fromDomain).orElse(null),
            track.isGateProposalsDisabled()
        );
    }
}
