package com.ridei.sessions.application;

import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.ManualLapEntry;
import com.ridei.sessions.domain.model.ManualLapTimeId;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

/**
 * @param id       generado por la app: reintentar el guardado no duplica el tiempo
 * @param trackId  C§1.14, opcional; sin él, {@code layoutId} es obligatorio como antes
 * @param layoutId obligatorio en un circuito cerrado con trazados; prohibido en {@code TRAIL_NETWORK}
 */
public record RecordManualLapTimeCommand(
    ManualLapTimeId id,
    RiderId riderId,
    VenueId venueId,
    TrackId trackId,
    LayoutId layoutId,
    MotorbikeId motorbikeId,
    ManualLapEntry entry
) {
    public RecordManualLapTimeCommand(
        ManualLapTimeId id, RiderId riderId, VenueId venueId, LayoutId layoutId, MotorbikeId motorbikeId, ManualLapEntry entry
    ) {
        this(id, riderId, venueId, null, layoutId, motorbikeId, entry);
    }
}
