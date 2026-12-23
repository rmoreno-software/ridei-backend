package com.ridei.sessions.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.GetEngineHoursUseCase;
import com.ridei.sessions.domain.model.EngineHoursContribution;
import com.ridei.sessions.domain.model.EngineHoursOrigin;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;

/**
 * C§1.11. No crida el garatge: una moto venuda o esborrada continua sortint amb el nom de la seva
 * sessió més recent (R52, END-43). Les motos surten de la més recent a la més antiga.
 */
public class EngineHoursService implements GetEngineHoursUseCase {

    private final EngineHoursRepositoryPort engineHours;

    public EngineHoursService(EngineHoursRepositoryPort engineHours) {
        this.engineHours = engineHours;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MotorbikeHours> engineHours(RiderId riderId, MotorbikeId motorbikeId) {
        Map<MotorbikeId, List<EngineHoursContribution>> byMotorbike = new LinkedHashMap<>();
        engineHours.findByRider(riderId).stream()
            .filter(c -> motorbikeId == null || c.motorbikeId().equals(motorbikeId))
            .sorted(Comparator.comparing(EngineHoursContribution::sessionStartedAt).reversed())
            .forEach(c -> byMotorbike.computeIfAbsent(c.motorbikeId(), m -> new ArrayList<>()).add(c));
        List<MotorbikeHours> result = new ArrayList<>();
        byMotorbike.forEach((motorbike, contributions) -> result.add(new MotorbikeHours(
            motorbike,
            contributions.get(0).motorbikeName(),
            contributions.stream().mapToLong(EngineHoursContribution::millis).sum(),
            contributions.stream().filter(c -> c.origin() == EngineHoursOrigin.ESTIMATED).mapToLong(EngineHoursContribution::millis).sum(),
            contributions.size())));
        return result;
    }
}
