package com.ridei.sessions.domain.model;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Resultado de cronometrar una tanda sobre un trazado.
 *
 * @param reversedDirection la tanda se rodó en sentido contrario al del catálogo; las vueltas se
 *                          cronometran igual, pero conviene revisar el sentido del trazado
 */
public record LapTiming(List<Lap> laps, int sectorCount, boolean reversedDirection) {

    /** Sense voltes ni sectors: models {@code NETWORK} sense porta i {@code NONE}, o sessió pendent. */
    public static final LapTiming NONE = new LapTiming(List.of(), 0, false);

    public LapTiming {
        laps = List.copyOf(laps);
        if (sectorCount < 0) throw new IllegalArgumentException("Sector count cannot be negative");
    }

    public List<Lap> validLaps() {
        return laps.stream().filter(Lap::isValid).toList();
    }

    public Optional<Lap> bestLap() {
        return validLaps().stream().min(Comparator.comparingLong(Lap::durationMillis));
    }

    /** Les mateixes voltes sense les que tenen parada (perfil off-road, R28): per a la millor, la ideal i els rècords. */
    public LapTiming withoutStopLaps() {
        return new LapTiming(laps.stream().filter(l -> !Boolean.TRUE.equals(l.hasStop())).toList(), sectorCount, reversedDirection);
    }

    public Optional<Lap> lap(int number) {
        return laps.stream().filter(l -> l.number() == number).findFirst();
    }

    /**
     * Velocidad mínima y máxima de la tanda, solo entre las vueltas válidas y sin parada (R8,
     * R24): una vuelta con paso por boxes llevaría la mínima casi a cero. Una parada desconocida
     * ({@code hasStop} nulo, vueltas antiguas) cuenta como sin parada. Vacío si ninguna vuelta que
     * cuente tiene rango.
     */
    public Optional<SpeedRange> speedRange() {
        return SpeedRange.span(laps.stream()
            .filter(Lap::countsForSessionSpeed)
            .flatMap(l -> l.speedRange().stream())
            .toList());
    }

    /** Mejor tiempo de cada sector entre las vueltas válidas. */
    public Optional<IdealLap> idealLap() {
        return IdealLap.from(validLaps(), sectorCount);
    }
}
