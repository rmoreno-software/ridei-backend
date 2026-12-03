package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.Optional;

import com.ridei.sessions.domain.model.SpeedRange;

/** Velocidad mínima y máxima en km/h. */
public record SpeedRangeDTO(double minKmh, double maxKmh) {

    /** {@code null} si no hay rango (vueltas cronometradas antes de guardarse la velocidad). */
    public static SpeedRangeDTO fromDomain(Optional<SpeedRange> range) {
        return range.map(r -> new SpeedRangeDTO(r.minKmh(), r.maxKmh())).orElse(null);
    }
}
