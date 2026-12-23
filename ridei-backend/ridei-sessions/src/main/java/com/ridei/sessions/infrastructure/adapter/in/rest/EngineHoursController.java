package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ridei.sessions.application.port.in.GetEngineHoursUseCase;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.RiderId;

import io.swagger.v3.oas.annotations.Operation;

/** Hores de motor (C§1.11). */
@RestController
@RequestMapping("/api/v1/sessions/engine-hours")
public class EngineHoursController {

    /**
     * @param totalMillis     suma exacta de les aportacions, amb les estimades; l'app l'arrodoneix al minut
     * @param estimatedMillis part estimada, de sessions sense traça (R81)
     */
    public record EngineHoursDTO(UUID motorbikeId, String motorbikeName, long totalMillis, long estimatedMillis, int sessionCount) {}

    private final GetEngineHoursUseCase engineHours;

    public EngineHoursController(GetEngineHoursUseCase engineHours) {
        this.engineHours = engineHours;
    }

    @Operation(summary = "Engine hours per motorbike", description = "Also sold or deleted motorbikes. Manual times never count. Optional filter: motorbikeId.")
    @GetMapping
    public List<EngineHoursDTO> engineHours(@RequestParam(required = false) String motorbikeId, Authentication authentication) {
        return engineHours.engineHours(RiderId.of(authentication.getName()), motorbikeId != null ? MotorbikeId.of(motorbikeId) : null)
            .stream()
            .map(h -> new EngineHoursDTO(h.motorbikeId().value(), h.motorbikeName(), h.totalMillis(), h.estimatedMillis(), h.sessionCount()))
            .toList();
    }
}
