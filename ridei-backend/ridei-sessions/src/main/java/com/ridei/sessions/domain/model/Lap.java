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
 *                     como sin parada. En el perfil circuito, siempre {@code null} si {@code speed}
 *                     lo es; en el off-road dice si hay una parada off-road (R28)
 * @param startedAt    {@code null} en una vuelta de red sin inicio fiable (R69)
 * @param durationMillis {@code null} en una vuelta de red sin tiempo (R69)
 * @param netTimeMillis tiempo menos la parte de las paradas que cae dentro (R28); {@code null} sin parada
 * @param direction    vueltas de red: sentido respecto a la puerta (R26); {@code null} en circuito
 * @param outsidePerimeter alguna muestra fuera del perímetro; {@code null} sin perímetro (R53)
 * @param gateStatus   estado de la puerta al cronometrar; {@code null} en circuito
 * @param source       origen de la vuelta; {@code GPS} si no se indica
 */
public record Lap(
    int number,
    Instant startedAt,
    Long durationMillis,
    List<Long> sectorMillis,
    double distanceMeters,
    LapValidity validity,
    SpeedRange speed,
    Boolean hasStop,
    Long netTimeMillis,
    LapDirection direction,
    Boolean outsidePerimeter,
    GateStatus gateStatus,
    LapSource source
) {
    public Lap {
        if (number < 1) throw new IllegalArgumentException("Lap numbers start at 1");
        if (direction == null && startedAt == null) throw new IllegalArgumentException("Lap start is required");
        if (direction == null && durationMillis == null) throw new IllegalArgumentException("Lap duration must be positive");
        if (durationMillis != null && durationMillis <= 0) throw new IllegalArgumentException("Lap duration must be positive");
        if (sectorMillis == null || (direction == null && sectorMillis.isEmpty())) {
            throw new IllegalArgumentException("Sector times are required");
        }
        if (validity == null) throw new IllegalArgumentException("Lap validity is required");
        if (direction == null && speed == null && hasStop != null) {
            throw new IllegalArgumentException("A lap without speed range cannot know whether it has a stop");
        }
        if (netTimeMillis != null && (durationMillis == null || netTimeMillis < 0 || netTimeMillis > durationMillis)) {
            throw new IllegalArgumentException("Net time must be between zero and the lap time");
        }
        if (source == null) source = LapSource.GPS;
        sectorMillis = Collections.unmodifiableList(new ArrayList<>(sectorMillis));
    }

    /** Vuelta de un circuito cerrado (perfil circuito), como antes de sesiones-enduro. */
    public Lap(int number, Instant startedAt, long durationMillis, List<Long> sectorMillis, double distanceMeters,
               LapValidity validity, SpeedRange speed, Boolean hasStop) {
        this(number, startedAt, Long.valueOf(durationMillis), sectorMillis, distanceMeters, validity, speed, hasStop,
            null, null, null, null, LapSource.GPS);
    }

    /** Vuelta de red (modelo {@code NETWORK}): sin sectores. */
    public static Lap network(int number, Instant startedAt, Long durationMillis, double distanceMeters,
                              LapValidity validity, SpeedRange speed, Boolean hasStop, Long netTimeMillis,
                              LapDirection direction, Boolean outsidePerimeter, GateStatus gateStatus) {
        if (direction == null) throw new IllegalArgumentException("A network lap needs its direction");
        return new Lap(number, startedAt, durationMillis, List.of(), distanceMeters, validity, speed, hasStop,
            netTimeMillis, direction, outsidePerimeter, gateStatus, LapSource.GPS);
    }

    public Lap withGateStatus(GateStatus newStatus) {
        return new Lap(number, startedAt, durationMillis, sectorMillis, distanceMeters, validity, speed, hasStop, netTimeMillis,
            direction, outsidePerimeter, newStatus, source);
    }

    /** Válida y con tiempo (R69). */
    public boolean isValid() {
        return validity == LapValidity.VALID && durationMillis != null;
    }

    /** Válida y sin parada conocida: entra en el rango de velocidad de la sesión (R8). */
    public boolean countsForSessionSpeed() {
        return isValid() && !Boolean.TRUE.equals(hasStop);
    }

    /** Todos los sectores cronometrados: la vuelta puede aportar a la vuelta ideal. */
    public boolean hasAllSectors() {
        return !sectorMillis.isEmpty() && sectorMillis.stream().allMatch(s -> s != null);
    }

    public Optional<Long> sector(int index) {
        return Optional.ofNullable(sectorMillis.get(index - 1));
    }

    public Optional<SpeedRange> speedRange() {
        return Optional.ofNullable(speed);
    }

    /** {@code null} si la vuelta no tiene inicio o tiempo (R69). */
    public Instant endedAt() {
        return startedAt == null || durationMillis == null ? null : startedAt.plusMillis(durationMillis);
    }
}
