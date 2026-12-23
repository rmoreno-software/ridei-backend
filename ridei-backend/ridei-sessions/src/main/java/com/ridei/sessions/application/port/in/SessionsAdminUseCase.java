package com.ridei.sessions.application.port.in;

import java.time.Instant;
import java.util.List;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

/** C§1.13: cua de revisió de sessions, desestimar {@code GATE_TO_FLIP} i impacte de la porta (rol ADMIN). */
public interface SessionsAdminUseCase {

    enum ReviewKind { GATE_DISCARDED, GATE_TO_FLIP }

    /** {@code oppositeRiderCount} i {@code crossingCount} només a {@code GATE_TO_FLIP}. */
    record ReviewItem(
        ReviewKind kind, VenueId venueId, String venueName, TrackId trackId, String trackName, Instant since, Gate line,
        int riderCount, Integer oppositeRiderCount, Integer crossingCount
    ) {}

    record ReviewPage(List<ReviewItem> content, int page, int size, long totalElements, int totalPages) {}

    /** R60: {@code variantCount} sempre 0 a F1. */
    record GateImpact(int lapCount, int riderCount, int variantCount) {}

    /** @param venueId filtre opcional · @param trackId filtre opcional */
    ReviewPage reviewQueue(VenueId venueId, TrackId trackId, int page, int size);

    /** Idempotent: sense avís no fa res. */
    void dismissGateFlipWarning(TrackId trackId);

    GateImpact gateImpact(TrackId trackId);
}
