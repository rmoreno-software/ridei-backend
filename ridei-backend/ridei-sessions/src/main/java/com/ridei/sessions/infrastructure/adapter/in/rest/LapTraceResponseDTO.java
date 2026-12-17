package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.Optional;

import com.ridei.sessions.domain.model.LapTrace;
import com.ridei.sessions.domain.model.SpeedRange;

/**
 * Una vuelta indexada por distancia para el visor de trazada (color = velocidad) y la
 * reproducción. {@code lap = 0} es la vuelta ideal cosida.
 *
 * @param minSpeedKmh la más baja de los {@code points[].v} no nulos (R12); {@code null} si ningún
 *                    punto tiene velocidad (nunca un 0 falso)
 * @param maxSpeedKmh la más alta, con la misma regla
 * @param points      d = distancia desde la meta (m, normalizada al trazado), t = ms desde el inicio
 *                    de la vuelta, v = km/h ({@code null} si el punto es un pico de GPS, R3),
 *                    lean = grados (null sin IMU)
 */
public record LapTraceResponseDTO(int lap, long timeMillis, int lengthMeters, Double minSpeedKmh, Double maxSpeedKmh, List<TracePointDTO> points) {

    public record TracePointDTO(double d, long t, Double v, double lat, double lon, Double lean) {}

    public static LapTraceResponseDTO fromDomain(LapTrace trace) {
        List<TracePointDTO> points = trace.points().stream()
            .map(p -> new TracePointDTO(p.distanceMeters(), p.elapsedMillis(), p.plausibleSpeedKmh(),
                p.position().latitude(), p.position().longitude(), p.leanDegrees()))
            .toList();
        Optional<SpeedRange> range = trace.plausibleSpeedRange();
        return new LapTraceResponseDTO(trace.lapNumber(), trace.durationMillis(), (int) Math.round(trace.lengthMeters()),
            range.map(SpeedRange::minKmh).orElse(null), range.map(SpeedRange::maxKmh).orElse(null), points);
    }
}
