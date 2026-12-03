package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ridei.sessions.application.SessionSummary;
import com.ridei.sessions.domain.model.IdealLap;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.TrackGeometry;

/**
 * Tarjeta del historial de sesiones. Tiempos en milisegundos.
 *
 * @param layoutPath dibujo del trazado con el que se cronometró (el snapshot de la sesión),
 *                   empezando en la meta; para la miniatura del día de rodada
 * @param finishLine [izquierda, derecha] mirando en el sentido de la marcha del catálogo
 * @param speed      mínima y máxima de la tanda entre las vueltas válidas; {@code null} si no hay
 */
public record SessionListItemDTO(
    UUID id,
    String name,
    Instant startedAt,
    UUID venueId,
    String venueName,
    UUID layoutId,
    String layoutName,
    SessionDetailResponseDTO.MotorbikeDTO motorbike,
    ConditionsDTO conditions,
    Long bestLapMillis,
    Long idealLapMillis,
    int lapCount,
    int validLapCount,
    boolean personalBest,
    List<PointDTO> layoutPath,
    List<PointDTO> finishLine,
    SpeedRangeDTO speed
) {
    public static SessionListItemDTO fromSummary(SessionSummary summary) {
        Session s = summary.session();
        TrackGeometry geometry = s.layout().geometry();
        return new SessionListItemDTO(
            s.id().value(), s.name(), s.startedAt(),
            s.layout().venueId().value(), s.layout().venueName(), s.layout().layoutId().value(), s.layout().layoutName(),
            SessionDetailResponseDTO.MotorbikeDTO.fromDomain(s.motorbike()),
            ConditionsDTO.fromDomain(s.conditions()),
            s.bestLap().map(Lap::durationMillis).orElse(null),
            s.idealLap().map(IdealLap::totalMillis).orElse(null),
            s.timing().laps().size(),
            s.timing().validLaps().size(),
            summary.personalBest(),
            geometry.path().stream().map(PointDTO::fromDomain).toList(),
            List.of(PointDTO.fromDomain(geometry.finishLine().left()), PointDTO.fromDomain(geometry.finishLine().right())),
            SpeedRangeDTO.fromDomain(s.timing().speedRange()));
    }
}
