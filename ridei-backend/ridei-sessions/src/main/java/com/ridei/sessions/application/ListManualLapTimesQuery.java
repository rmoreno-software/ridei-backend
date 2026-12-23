package com.ridei.sessions.application;

import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.TrackId;

/** Filtros opcionales ({@code null} = todos). */
public record ListManualLapTimesQuery(RiderId riderId, LayoutId layoutId, TrackId trackId, MotorbikeId motorbikeId) {

    public ListManualLapTimesQuery(RiderId riderId, LayoutId layoutId, MotorbikeId motorbikeId) {
        this(riderId, layoutId, null, motorbikeId);
    }
}
