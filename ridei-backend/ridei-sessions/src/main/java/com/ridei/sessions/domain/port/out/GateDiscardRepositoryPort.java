package com.ridei.sessions.domain.port.out;

import java.time.Instant;
import java.util.List;

import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.TrackId;

/** Propostes de porta descartades (R57, R58). */
public interface GateDiscardRepositoryPort {

    /** Idempotent per pista, pilot, proposta i motiu. */
    void save(GateDiscard discard);

    List<GateDiscard> findByTrackAndRider(TrackId trackId, RiderId riderId);

    /** Les de la pista posteriors a {@code since}, de tots els pilots (cua de revisió, C§1.13). */
    List<GateDiscard> findByTrack(TrackId trackId, Instant since);

    void deleteByTrack(TrackId trackId);

    /** Pistes amb algun descart "no és la sortida" (cua de revisió, C§1.13). */
    List<TrackId> tracksWithNotTheStartDiscards();
}
