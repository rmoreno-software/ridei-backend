package com.ridei.circuits.infrastructure.adapter.in.rest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.ridei.circuits.application.CreateRiderGateCommand;
import com.ridei.circuits.application.port.in.CreateRiderGateUseCase;
import com.ridei.circuits.application.port.in.ListCatalogChangesUseCase;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;

/**
 * Endpoints interns per a {@code ridei-sessions} (C§1.4, C§1.6). {@code SecurityConfig} només hi
 * deixa passar el token de servei (rol {@code SERVICE}); el proxy públic no els exposa.
 */
@Tag(name = "Internal", description = "Només per a altres serveis de Ridei, amb token de servei.")
@RestController
@RequestMapping("/api/v1/circuits/internal")
@AllArgsConstructor
public class InternalCatalogController {

    private final ListCatalogChangesUseCase listCatalogChangesUseCase;
    private final CreateRiderGateUseCase createRiderGateUseCase;

    @Operation(summary = "Catalog change log",
        description = "Entries with seq > after, in seq order (assigned in commit order). limit 1–1000, default 500. Empty: lastSeq = after.")
    @GetMapping("/catalog-changes")
    public CatalogChangesResponseDTO catalogChanges(@RequestParam(defaultValue = "0") long after,
                                                    @RequestParam(defaultValue = "500") int limit) {
        return CatalogChangesResponseDTO.fromDomain(listCatalogChangesUseCase.list(after, limit));
    }

    @Operation(summary = "Create a rider's gate",
        description = "PENDING_REVIEW. Not idempotent: 409 GATE_ALREADY_EXISTS the second time. 422 GATE_PROPOSALS_DISABLED or NOT_A_TRAIL_NETWORK.")
    @PostMapping("/venues/{venueId}/tracks/{trackId}/gate")
    @ResponseStatus(HttpStatus.CREATED)
    public VenueResponseDTO createRiderGate(@PathVariable String venueId, @PathVariable String trackId,
                                            @Valid @RequestBody GateLineRequestDTO request) {
        return VenueResponseDTO.fromDomain(createRiderGateUseCase.createRiderGate(
            new CreateRiderGateCommand(VenueId.of(venueId), TrackId.of(trackId), PolygonDTOs.line(request.line()))));
    }
}
