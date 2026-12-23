package com.ridei.sessions.application;

import java.util.List;

import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.RecordingTimeZone;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

/**
 * Pujada d'una sessió (C§1.7).
 *
 * @param sessionId          generado por la app al empezar a grabar: reintentar la subida no duplica la sesión
 * @param venueId            {@code null} sense recinte (R12)
 * @param trackId            {@code null}: es dedueix del traçat o amb R62
 * @param layoutId           {@code null} sense traçat; s'ignora en una pista de xarxa o de trial
 * @param fixedLevel         {@code null}: {@code LAYOUT} amb traçat, si no {@code NONE}
 * @param timeZone           zona horaria del móvil al empezar a grabar; {@code null} si no llegó o no era válida
 * @param continuesSessionId sessió anterior de la mateixa gravació (R63); {@code null} si no n'hi ha
 * @param altitudeSource     {@code null}: la que porten les mostres
 * @param pauses             pauses de la gravació (R64), encara sense netejar
 */
public record RecordSessionCommand(
    SessionId sessionId,
    RiderId riderId,
    VenueId venueId,
    TrackId trackId,
    LayoutId layoutId,
    FixedLevel fixedLevel,
    MotorbikeId motorbikeId,
    String name,
    Conditions conditions,
    String notes,
    RecordingTimeZone timeZone,
    SessionId continuesSessionId,
    AltitudeSource altitudeSource,
    List<Pause> pauses,
    List<TelemetrySample> samples
) {

    public RecordSessionCommand {
        pauses = pauses == null ? List.of() : List.copyOf(pauses);
    }

    /** App anterior a sesiones-enduro: recinte i traçat, sense pista ni la resta de camps nous. */
    public RecordSessionCommand(
        SessionId sessionId, RiderId riderId, VenueId venueId, LayoutId layoutId, MotorbikeId motorbikeId, String name,
        Conditions conditions, String notes, RecordingTimeZone timeZone, List<TelemetrySample> samples
    ) {
        this(sessionId, riderId, venueId, null, layoutId, null, motorbikeId, name, conditions, notes, timeZone, null, null, List.of(), samples);
    }
}
