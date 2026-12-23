package com.ridei.circuits.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;

import com.ridei.circuits.domain.model.SitePolygon;

/** Paddock o àrea de pista (C§2.1): l'{@code id} es conserva si s'arxiva i es recupera (R85). */
public record AreaDTO(UUID id, List<PathPointDTO> polygon) {

    public static AreaDTO fromDomain(SitePolygon area) {
        return new AreaDTO(area.getId().value(), PolygonDTOs.points(area.getPolygon()));
    }
}
