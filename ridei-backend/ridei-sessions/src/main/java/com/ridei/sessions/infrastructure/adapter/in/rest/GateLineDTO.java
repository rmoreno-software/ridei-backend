package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.List;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GeoPoint;

/** Línia de porta {@code [esquerra, dreta]} (C§2.2): dos punts. Si no ho és, 400. */
final class GateLineDTO {

    private GateLineDTO() {}

    static Gate toGate(List<PointDTO> line) {
        if (line == null || line.size() != 2 || line.contains(null)) throw new IllegalArgumentException("A gate line needs two points");
        return Gate.of(GeoPoint.of(line.get(0).latitude(), line.get(0).longitude()),
            GeoPoint.of(line.get(1).latitude(), line.get(1).longitude()));
    }

    static List<PointDTO> fromGate(Gate gate) {
        return List.of(PointDTO.fromDomain(gate.left()), PointDTO.fromDomain(gate.right()));
    }
}
