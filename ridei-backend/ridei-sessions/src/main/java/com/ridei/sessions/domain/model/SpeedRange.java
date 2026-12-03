package com.ridei.sessions.domain.model;

import java.util.Collection;
import java.util.Optional;

/**
 * Velocidad mínima y máxima (km/h) de una vuelta o de un conjunto de vueltas.
 *
 * <p>La de una vuelta sale de los mismos puntos que su traza (velocidad GPS, o derivada de las
 * posiciones si el logger no la envía), así coincide con lo que enseña el visor de trazada.
 */
public record SpeedRange(double minKmh, double maxKmh) {

    public SpeedRange {
        if (!Double.isFinite(minKmh) || !Double.isFinite(maxKmh) || minKmh < 0 || maxKmh < minKmh) {
            throw new IllegalArgumentException("Speed range must satisfy 0 <= min <= max");
        }
    }

    /** La mínima de las mínimas y la máxima de las máximas; vacío si no hay ninguna. */
    public static Optional<SpeedRange> span(Collection<SpeedRange> ranges) {
        if (ranges.isEmpty()) return Optional.empty();
        double min = ranges.stream().mapToDouble(SpeedRange::minKmh).min().orElseThrow();
        double max = ranges.stream().mapToDouble(SpeedRange::maxKmh).max().orElseThrow();
        return Optional.of(new SpeedRange(min, max));
    }
}
