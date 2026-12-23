package com.ridei.sessions.infrastructure.adapter.in.rest;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ridei.sessions.application.port.in.ChangeSessionAssociationUseCase;
import com.ridei.sessions.application.port.in.GateMarkUseCase;
import com.ridei.sessions.application.port.in.GateProposalUseCase;
import com.ridei.sessions.application.port.in.GetSessionUseCase;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;

/**
 * Accions del pilot sobre una sessió seva (C§1.9, C§1.10): proposta de porta, "Marcar porta aquí"
 * i associació. Totes tornen el detall, que pot venir {@code REPROCESSING}.
 */
@RestController
@RequestMapping("/api/v1/sessions/{sessionId}")
public class SessionActionsController {

    private final GateProposalUseCase gateProposals;
    private final GateMarkUseCase gateMarks;
    private final ChangeSessionAssociationUseCase changeAssociation;
    private final GetSessionUseCase getSession;

    public SessionActionsController(
        GateProposalUseCase gateProposals, GateMarkUseCase gateMarks, ChangeSessionAssociationUseCase changeAssociation,
        GetSessionUseCase getSession
    ) {
        this.gateProposals = gateProposals;
        this.gateMarks = gateMarks;
        this.changeAssociation = changeAssociation;
        this.getSession = getSession;
    }

    @Operation(summary = "Use the gate proposal as the track's gate",
        description = "Empty body: the proposal as it is. With line: the rider moved it, same orientation. Also recovers a discarded proposal. 409 GATE_ALREADY_EXISTS / NO_GATE_PROPOSAL, 422 GATE_PROPOSALS_DISABLED / NOT_A_TRAIL_NETWORK.")
    @PostMapping("/gate-proposal/confirm")
    public SessionDetailResponseDTO confirm(
        @PathVariable String sessionId,
        @RequestBody(required = false) GateLineRequestDTO dto,
        Authentication authentication
    ) {
        RiderId rider = rider(authentication);
        Session session = gateProposals.confirm(rider, SessionId.of(sessionId),
            dto == null || dto.line() == null ? null : GateLineDTO.toGate(dto.line()));
        return detail(rider, session);
    }

    @Operation(summary = "Discard the gate proposal", description = "reason: NOT_THE_START or NOT_NOW (R57). Idempotent. 409 NO_GATE_PROPOSAL.")
    @PostMapping("/gate-proposal/discard")
    public SessionDetailResponseDTO discard(
        @PathVariable String sessionId,
        @RequestBody @Valid DiscardGateProposalRequestDTO dto,
        Authentication authentication
    ) {
        RiderId rider = rider(authentication);
        return detail(rider, gateProposals.discard(rider, SessionId.of(sessionId), dto.reason()));
    }

    @Operation(summary = "Preview a hand-marked gate", description = "Crossings of the rider through the line on every session of the track, whether the rider must choose the direction, and the oriented line. Saves nothing.")
    @PostMapping("/gate-marks/preview")
    public GateMarkPreviewResponseDTO previewMark(
        @PathVariable String sessionId,
        @RequestBody GateLineRequestDTO dto,
        Authentication authentication
    ) {
        return GateMarkPreviewResponseDTO.from(
            gateMarks.preview(rider(authentication), SessionId.of(sessionId), GateLineDTO.toGate(dto.line())));
    }

    @Operation(summary = "Mark the gate here", description = "orientation MAJORITY or AS_SENT (R88). 409 GATE_ALREADY_EXISTS, 422 GATE_DIRECTION_REQUIRED / GATE_DIRECTION_DECIDED / GATE_PROPOSALS_DISABLED / NOT_A_TRAIL_NETWORK.")
    @PostMapping("/gate-marks")
    public SessionDetailResponseDTO mark(
        @PathVariable String sessionId,
        @RequestBody @Valid MarkGateRequestDTO dto,
        Authentication authentication
    ) {
        RiderId rider = rider(authentication);
        return detail(rider, gateMarks.mark(rider, SessionId.of(sessionId), GateLineDTO.toGate(dto.line()), dto.orientation()));
    }

    @Operation(summary = "Associate, choose or correct the venue, track or layout",
        description = "{venueId, trackId, layoutId} or {noVenue: true}. Fixes the lowest level sent and every level above (R89), applies to every linked continuation and reprocesses. 422 SESSION_HAS_NO_SAMPLES / LAYOUT_REQUIRED / CATALOG_MISMATCH.")
    @PutMapping("/association")
    public SessionDetailResponseDTO associate(
        @PathVariable String sessionId,
        @RequestBody ChangeAssociationRequestDTO dto,
        Authentication authentication
    ) {
        RiderId rider = rider(authentication);
        return detail(rider, changeAssociation.change(dto.toCommand(rider, SessionId.of(sessionId))));
    }

    private SessionDetailResponseDTO detail(RiderId rider, Session session) {
        return SessionDetailResponseDTO.fromDetail(getSession.get(rider, session.id()));
    }

    private static RiderId rider(Authentication authentication) {
        return RiderId.of(authentication.getName());
    }
}
