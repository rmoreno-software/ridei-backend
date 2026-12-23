package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ridei.sessions.application.port.in.SessionsAdminUseCase;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

import io.swagger.v3.oas.annotations.Operation;

/** Administració de les propostes i del sentit de la porta (C§1.13). Només {@code ADMIN} (SecurityConfig). */
@RestController
@RequestMapping("/api/v1/sessions/admin")
public class SessionsAdminController {

    /**
     * Mateix format que la cua de circuits (§1.3). {@code oppositeRiderCount} i {@code crossingCount}
     * només surten a {@code GATE_TO_FLIP}.
     */
    public record ReviewItemDTO(
        SessionsAdminUseCase.ReviewKind kind, UUID venueId, String venueName, UUID trackId, String trackName, Instant since,
        List<PointDTO> line, int riderCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer oppositeRiderCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer crossingCount
    ) {}

    public record ReviewPageDTO(List<ReviewItemDTO> content, int page, int size, long totalElements, int totalPages) {}

    public record GateImpactDTO(int lapCount, int riderCount, int variantCount) {}

    private final SessionsAdminUseCase admin;

    public SessionsAdminController(SessionsAdminUseCase admin) {
        this.admin = admin;
    }

    @Operation(summary = "Sessions review queue", description = "GATE_DISCARDED and GATE_TO_FLIP items, oldest first. Optional filters: venueId, trackId.")
    @GetMapping("/review-queue")
    public ReviewPageDTO reviewQueue(
        @RequestParam(required = false) String venueId,
        @RequestParam(required = false) String trackId,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        SessionsAdminUseCase.ReviewPage result = admin.reviewQueue(
            venueId != null ? VenueId.of(venueId) : null, trackId != null ? TrackId.of(trackId) : null, page, size);
        return new ReviewPageDTO(
            result.content().stream().map(i -> new ReviewItemDTO(i.kind(), i.venueId().value(), i.venueName(), i.trackId().value(),
                i.trackName(), i.since(), GateLineDTO.fromGate(i.line()), i.riderCount(), i.oppositeRiderCount(), i.crossingCount()))
                .toList(),
            result.page(), result.size(), result.totalElements(), result.totalPages());
    }

    @Operation(summary = "Dismiss the gate-flip warning of a track", description = "Idempotent: 204 also without a warning.")
    @PostMapping("/tracks/{trackId}/gate-flip-warning/dismiss")
    public ResponseEntity<Void> dismissGateFlipWarning(@PathVariable String trackId) {
        admin.dismissGateFlipWarning(TrackId.of(trackId));
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "What would disappear with the track's gate", description = "variantCount is always 0 until F2 (R60).")
    @GetMapping("/tracks/{trackId}/gate-impact")
    public GateImpactDTO gateImpact(@PathVariable String trackId) {
        SessionsAdminUseCase.GateImpact impact = admin.gateImpact(TrackId.of(trackId));
        return new GateImpactDTO(impact.lapCount(), impact.riderCount(), impact.variantCount());
    }
}
