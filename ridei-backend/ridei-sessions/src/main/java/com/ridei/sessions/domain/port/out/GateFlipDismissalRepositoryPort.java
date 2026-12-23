package com.ridei.sessions.domain.port.out;

import java.util.Optional;
import java.util.UUID;

import com.ridei.sessions.domain.model.GateFlipDismissal;
import com.ridei.sessions.domain.model.TrackId;

/** Desestimacions de l'avís de girar la porta (D8). */
public interface GateFlipDismissalRepositoryPort {

    void save(GateFlipDismissal dismissal);

    Optional<GateFlipDismissal> find(TrackId trackId, UUID gateId);

    /** Girar la porta esborra les desestimacions de la pista (D8). */
    void deleteDismissalsByTrack(TrackId trackId);
}
