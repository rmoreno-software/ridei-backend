package com.ridei.sessions.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Vuelta cronometrada: de un paso por meta al siguiente.
 *
 * @param sectorMillis tiempo de cada sector; un elemento es {@code null} si no se detectó el
 *                     paso por alguna de sus puertas
 * @param speed        velocidad mínima y máxima dentro de la vuelta, sin picos de GPS (R3);
 *                     {@code null} en vueltas cronometradas antes de guardarse, hasta que se
 *                     rellenan al arrancar el servicio o se recalcula la sesión
 * @param hasStop      la vuelta tiene una parada (R24: &lt; 10 km/h durante 5 s o más). No cambia
 *                     su validez ni su rango, solo la saca del rango de la sesión.
 *                     {@code null} = desconocido (rango calculado antes de la v0.3), que cuenta
 *                     como sin parada. Siempre {@code null} si {@code speed} lo es
 */
public record Lap(
    int number,
    Instant startedAt,
    long durationMillis,
    List<Long> sectorMillis,
    double distanceMeters,
    LapValidity validity,
    SpeedRange speed,
    Boolean hasStop
) {
    public Lap {
        if (number < 1) throw new IllegalArgumentException("Lap numbers start at 1");
        if (startedAt == null) throw new IllegalArgumentException("Lap start is required");
        if (durationMillis <= 0) throw new IllegalArgumentException("Lap duration must be positive");
        if (sectorMillis == null || sectorMillis.isEmpty()) throw new IllegalArgumentException("Sector times are required");
        if (validity == null) throw new IllegalArgumentException("Lap validity is required");
        if (speed == null && hasStop != null) throw new IllegalArgumentException("A lap without speed range cannot know whether it has a stop");
        sectorMillis = Collections.unmodifiableList(new ArrayList<>(sectorMillis));
    }

    public boolean isValid() {
        return validity == LapValidity.VALID;
    }

    /** Válida y sin parada conocida: entra en el rango de velocidad de la sesión (R8). */
    public boolean countsForSessionSpeed() {
        return isValid() && !Boolean.TRUE.equals(hasStop);
    }

    /** Todos los sectores cronometrados: la vuelta puede aportar a la vuelta ideal. */
    public boolean hasAllSectors() {
        return sectorMillis.stream().allMatch(s -> s != null);
    }

    public Optional<Long> sector(int index) {
        return Optional.ofNullable(sectorMillis.get(index - 1));
    }

    public Optional<SpeedRange> speedRange() {
        return Optional.ofNullable(speed);
    }

    public Instant endedAt() {
        return startedAt.plusMillis(durationMillis);
    }
}
