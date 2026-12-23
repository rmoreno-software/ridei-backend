package com.ridei.circuits.infrastructure.adapter.in.rest;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ridei.circuits.application.DeleteGateCommand;
import com.ridei.circuits.application.PlaceGateCommand;
import com.ridei.circuits.application.SetGateProposalsCommand;
import com.ridei.circuits.application.SetPaddockCommand;
import com.ridei.circuits.application.SetPerimeterCommand;
import com.ridei.circuits.application.SetTrackAreaCommand;
import com.ridei.circuits.application.port.in.DeleteGateUseCase;
import com.ridei.circuits.application.port.in.FlipGateUseCase;
import com.ridei.circuits.application.port.in.PlaceGateUseCase;
import com.ridei.circuits.application.port.in.PreviewPerimeterUseCase;
import com.ridei.circuits.application.port.in.RemovePaddockUseCase;
import com.ridei.circuits.application.port.in.RemoveTrackAreaUseCase;
import com.ridei.circuits.application.port.in.SetGateProposalsUseCase;
import com.ridei.circuits.application.port.in.SetPaddockUseCase;
import com.ridei.circuits.application.port.in.SetPerimeterUseCase;
import com.ridei.circuits.application.port.in.SetTrackAreaUseCase;
import com.ridei.circuits.application.port.in.VerifyGateUseCase;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;

/**
 * Perímetre, paddock, àrees de pista i porta (C§1.2). {@code SecurityConfig} exigeix {@code ADMIN}
 * a tot {@code /admin/**}. Tots tornen el recinte sencer, excepte la vista prèvia.
 */
@Tag(name = "Admin", description = "Administración del catálogo. Requiere un token con rol ADMIN.")
@RestController
@RequestMapping("/api/v1/circuits/admin/venues/{venueId}")
@AllArgsConstructor
public class AdminSiteController {

    private final PreviewPerimeterUseCase previewPerimeterUseCase;
    private final SetPerimeterUseCase setPerimeterUseCase;
    private final SetPaddockUseCase setPaddockUseCase;
    private final RemovePaddockUseCase removePaddockUseCase;
    private final SetTrackAreaUseCase setTrackAreaUseCase;
    private final RemoveTrackAreaUseCase removeTrackAreaUseCase;
    private final PlaceGateUseCase placeGateUseCase;
    private final VerifyGateUseCase verifyGateUseCase;
    private final FlipGateUseCase flipGateUseCase;
    private final DeleteGateUseCase deleteGateUseCase;
    private final SetGateProposalsUseCase setGateProposalsUseCase;

    // ── Perímetre (R4, R85) ─────────────────────────────────────────────────────────────

    @Operation(summary = "Preview a perimeter",
        description = "What a new perimeter would clip or archive (paddock, track areas, gates) and what it would make restorable. Saves nothing.")
    @PostMapping("/perimeter/preview")
    public PerimeterImpactResponseDTO previewPerimeter(@PathVariable String venueId, @Valid @RequestBody PolygonRequestDTO request) {
        return PerimeterImpactResponseDTO.fromDomain(
            previewPerimeterUseCase.preview(VenueId.of(venueId), PolygonDTOs.polygon(request.polygon())));
    }

    @Operation(summary = "Draw or change the perimeter",
        description = "Clips or archives what falls outside (R85). Needs confirmPaddockArchive=true if the paddock would be archived (409 PADDOCK_ARCHIVE_NOT_CONFIRMED). restore[] reactivates restorable elements with the same id (422 NOT_RESTORABLE; 409 GATE_ALREADY_EXISTS).")
    @PutMapping("/perimeter")
    public VenueResponseDTO setPerimeter(@PathVariable String venueId, @Valid @RequestBody PerimeterRequestDTO request) {
        return VenueResponseDTO.fromDomain(setPerimeterUseCase.setPerimeter(new SetPerimeterCommand(
            VenueId.of(venueId), PolygonDTOs.polygon(request.polygon()), request.confirmed(), request.restoreRefs())));
    }

    // ── Paddock (R5) i àrees (R56) ──────────────────────────────────────────────────────

    @Operation(summary = "Draw or change the paddock",
        description = "Must be inside the perimeter (400 OUTSIDE_PERIMETER; 422 PERIMETER_REQUIRED without perimeter).")
    @PutMapping("/paddock")
    public VenueResponseDTO setPaddock(@PathVariable String venueId, @Valid @RequestBody PolygonRequestDTO request) {
        return VenueResponseDTO.fromDomain(setPaddockUseCase.setPaddock(
            new SetPaddockCommand(VenueId.of(venueId), PolygonDTOs.polygon(request.polygon()))));
    }

    @Operation(summary = "Delete the paddock", description = "Idempotent: without paddock, 200 and nothing changes.")
    @DeleteMapping("/paddock")
    public VenueResponseDTO removePaddock(@PathVariable String venueId) {
        return VenueResponseDTO.fromDomain(removePaddockUseCase.removePaddock(VenueId.of(venueId)));
    }

    @Operation(summary = "Draw or change a track area",
        description = "Must be inside the perimeter (400 OUTSIDE_PERIMETER; 422 PERIMETER_REQUIRED without perimeter). Any track type.")
    @PutMapping("/tracks/{trackId}/area")
    public VenueResponseDTO setTrackArea(@PathVariable String venueId, @PathVariable String trackId,
                                         @Valid @RequestBody PolygonRequestDTO request) {
        return VenueResponseDTO.fromDomain(setTrackAreaUseCase.setTrackArea(
            new SetTrackAreaCommand(VenueId.of(venueId), TrackId.of(trackId), PolygonDTOs.polygon(request.polygon()))));
    }

    @Operation(summary = "Delete a track area", description = "Idempotent.")
    @DeleteMapping("/tracks/{trackId}/area")
    public VenueResponseDTO removeTrackArea(@PathVariable String venueId, @PathVariable String trackId) {
        return VenueResponseDTO.fromDomain(removeTrackAreaUseCase.removeTrackArea(VenueId.of(venueId), TrackId.of(trackId)));
    }

    // ── Porta (R6, R58–R60, R88) ────────────────────────────────────────────────────────

    @Operation(summary = "Create or move the gate",
        description = "line = [left, right] looking in the gate's direction. Stays VERIFIED and re-enables proposals. 422 NOT_A_TRAIL_NETWORK on a closed circuit.")
    @PutMapping("/tracks/{trackId}/gate")
    public VenueResponseDTO placeGate(@PathVariable String venueId, @PathVariable String trackId,
                                      @Valid @RequestBody GateLineRequestDTO request) {
        return VenueResponseDTO.fromDomain(placeGateUseCase.placeGate(
            new PlaceGateCommand(VenueId.of(venueId), TrackId.of(trackId), PolygonDTOs.line(request.line()))));
    }

    @Operation(summary = "Verify the gate", description = "PENDING_REVIEW → VERIFIED. Moves nothing. 404 GATE_NOT_FOUND without gate.")
    @PostMapping("/tracks/{trackId}/gate/verify")
    public VenueResponseDTO verifyGate(@PathVariable String venueId, @PathVariable String trackId) {
        return VenueResponseDTO.fromDomain(verifyGateUseCase.verifyGate(VenueId.of(venueId), TrackId.of(trackId)));
    }

    @Operation(summary = "Flip the gate", description = "Swaps left and right; stays VERIFIED. Not idempotent: every call flips it.")
    @PostMapping("/tracks/{trackId}/gate/flip")
    public VenueResponseDTO flipGate(@PathVariable String venueId, @PathVariable String trackId) {
        return VenueResponseDTO.fromDomain(flipGateUseCase.flipGate(VenueId.of(venueId), TrackId.of(trackId)));
    }

    @Operation(summary = "Delete the gate",
        description = "With disableProposals=true, marks \"don't propose any more\" (R60). 404 GATE_NOT_FOUND without gate. Check the impact in sessions first.")
    @DeleteMapping("/tracks/{trackId}/gate")
    public VenueResponseDTO deleteGate(@PathVariable String venueId, @PathVariable String trackId,
                                       @RequestParam(defaultValue = "false") boolean disableProposals) {
        return VenueResponseDTO.fromDomain(deleteGateUseCase.deleteGate(
            new DeleteGateCommand(VenueId.of(venueId), TrackId.of(trackId), disableProposals)));
    }

    @Operation(summary = "Enable or disable gate proposals", description = "Idempotent. Leaves GATE_PROPOSALS_CHANGED in the change log when it changes.")
    @PutMapping("/tracks/{trackId}/gate-proposals")
    public VenueResponseDTO setGateProposals(@PathVariable String venueId, @PathVariable String trackId,
                                             @Valid @RequestBody GateProposalsRequestDTO request) {
        return VenueResponseDTO.fromDomain(setGateProposalsUseCase.setGateProposals(
            new SetGateProposalsCommand(VenueId.of(venueId), TrackId.of(trackId), request.disabled())));
    }
}
