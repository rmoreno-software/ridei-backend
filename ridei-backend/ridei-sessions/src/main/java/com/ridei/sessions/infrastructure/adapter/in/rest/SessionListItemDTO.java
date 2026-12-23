package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ridei.sessions.application.SessionSummary;
import com.ridei.sessions.domain.model.IdealLap;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.RecordingTimeZone;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.TrackGeometry;

/**
 * Tarjeta del historial de sesiones. Tiempos en milisegundos.
 *
 * <p>C§1.8: {@code venueId}, {@code venueName}, {@code layoutId} y {@code layoutName} son
 * nulables; los campos de pista, procesamiento, asociación y métricas son nuevos.
 *
 * @param layoutPath dibujo del trazado con el que se cronometró (el snapshot de la sesión),
 *                   empezando en la meta; vacío sin trazado o si el trazado no tiene dibujo
 * @param finishLine [izquierda, derecha] mirando en el sentido de la marcha del catálogo; {@code null} igual
 * @param metrics    {@code null} mientras es {@code PENDING} o sin traza
 * @param timeZone   zona horaria del móvil al empezar a grabar, para el día de rodada (R16);
 *                   {@code null} si la sesión se subió sin zona o con una no válida
 * @param speed      mínima y máxima de la tanda entre las vueltas válidas sin parada (R8);
 *                   {@code null} si ninguna tiene rango
 */
public record SessionListItemDTO(
    UUID id,
    String name,
    Instant startedAt,
    String timeZone,
    UUID venueId,
    String venueName,
    UUID layoutId,
    String layoutName,
    UUID trackId,
    String trackName,
    TrackType trackType,
    ProcessingState processingState,
    AssociationStatus associationStatus,
    TimingModel timingModel,
    boolean outsideVenue,
    SessionDetailResponseDTO.ContinuationDTO continuation,
    MetricsDTO metrics,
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
    public record MetricsDTO(long durationMillis, long movingMillis, long distanceMeters) {}

    public static SessionListItemDTO fromSummary(SessionSummary summary) {
        Session s = summary.session();
        SessionAssociation a = s.association();
        boolean layoutModel = s.timingModel() == TimingModel.LAYOUT;
        TrackGeometry geometry = s.layout() != null ? s.layout().geometry() : null;
        SessionMetrics m = s.processing().metrics();
        return new SessionListItemDTO(
            s.id().value(), s.name(), s.startedAt(), s.timeZone().map(RecordingTimeZone::id).orElse(null),
            a.venue() != null ? a.venue().id().value() : null,
            a.venue() != null ? a.venue().name() : null,
            a.layout() != null ? a.layout().id().value() : null,
            a.layout() != null ? a.layout().name() : null,
            a.track() != null ? a.track().id().value() : null,
            a.track() != null ? a.track().name() : null,
            a.track() != null ? a.track().type() : null,
            s.processingState(),
            a.status(),
            s.timingModel(),
            s.processing().outsideVenue(),
            new SessionDetailResponseDTO.ContinuationDTO(
                summary.continuation().previousSessionId() != null ? summary.continuation().previousSessionId().value() : null,
                summary.continuation().nextSessionId() != null ? summary.continuation().nextSessionId().value() : null),
            m == null ? null : new MetricsDTO(m.durationMillis(), m.movingMillis(), m.distanceMeters()),
            SessionDetailResponseDTO.MotorbikeDTO.fromDomain(s.motorbike()),
            ConditionsDTO.fromDomain(s.conditions()),
            layoutModel ? s.bestLap().map(Lap::durationMillis).orElse(null) : null,
            layoutModel ? s.idealLap().map(IdealLap::totalMillis).orElse(null) : null,
            s.timing().laps().size(),
            s.timing().validLaps().size(),
            layoutModel && summary.personalBest(),
            geometry != null ? geometry.path().stream().map(PointDTO::fromDomain).toList() : List.of(),
            geometry != null
                ? List.of(PointDTO.fromDomain(geometry.finishLine().left()), PointDTO.fromDomain(geometry.finishLine().right()))
                : null,
            layoutModel ? SpeedRangeDTO.fromDomain(s.timing().speedRange()) : null);
    }
}
