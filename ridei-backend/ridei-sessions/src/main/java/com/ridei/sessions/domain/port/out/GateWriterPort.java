package com.ridei.sessions.domain.port.out;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

/** {@code POST /api/v1/circuits/internal/venues/{venueId}/tracks/{trackId}/gate} (C§1.6), amb el token de servei. */
public interface GateWriterPort {

    /**
     * Crea la porta {@code PENDING_REVIEW} (R8) amb la línia ja orientada {@code [esquerra, dreta]}.
     *
     * @throws com.ridei.sessions.domain.exception.GateAlreadyExistsException      409
     * @throws com.ridei.sessions.domain.exception.GateProposalsDisabledException  422
     * @throws com.ridei.sessions.domain.exception.NotATrailNetworkException       422
     * @throws IllegalArgumentException                                            400: línia no vàlida o fora del perímetre
     * @throws com.ridei.sessions.domain.exception.ExternalServiceUnavailableException circuits no respon
     */
    void createRiderGate(VenueId venueId, TrackId trackId, Gate line);
}
