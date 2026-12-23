package com.ridei.sessions.infrastructure.adapter.in.rest;

import com.ridei.sessions.application.ChangeAssociationCommand;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

/**
 * Associar, triar o corregir el recinte, la pista o el traçat (C§1.10): {@code venueId} i
 * {@code trackId} (i {@code layoutId} en un circuit tancat amb traçats), o bé {@code noVenue: true}
 * sol. Un cos incoherent és 400.
 */
public record ChangeAssociationRequestDTO(String venueId, String trackId, String layoutId, Boolean noVenue) {

    ChangeAssociationCommand toCommand(RiderId rider, SessionId sessionId) {
        return new ChangeAssociationCommand(rider, sessionId,
            present(venueId) ? VenueId.of(venueId) : null,
            present(trackId) ? TrackId.of(trackId) : null,
            present(layoutId) ? LayoutId.of(layoutId) : null,
            Boolean.TRUE.equals(noVenue));
    }

    private static boolean present(String id) {
        return id != null && !id.isBlank();
    }
}
