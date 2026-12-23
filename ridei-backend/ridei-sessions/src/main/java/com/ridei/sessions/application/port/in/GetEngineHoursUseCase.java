package com.ridei.sessions.application.port.in;

import java.util.List;

import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RiderId;

/** C§1.11: hores de motor per moto, a partir de les aportacions del pilot (R49–R52). */
public interface GetEngineHoursUseCase {

    record MotorbikeHours(MotorbikeId motorbikeId, String motorbikeName, long totalMillis, long estimatedMillis, int sessionCount) {}

    /** @param motorbikeId {@code null}: totes les motos amb alguna aportació */
    List<MotorbikeHours> engineHours(RiderId riderId, MotorbikeId motorbikeId);
}
