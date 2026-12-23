package com.ridei.sessions.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;

/** Creuaments de la porta de cada sessió, per al sentit majoritari (R88). */
public interface GateCrossingRepositoryPort {

    /** Reemplaça tots els creuaments de la sessió (no els afegeix). */
    void replaceForSession(SessionId sessionId, List<GateCrossingRecord> crossings);

    /** Els d'aquesta porta des de {@code since}. */
    List<GateCrossingRecord> findByGate(TrackId trackId, UUID gateId, Instant since);

    /** Porta d'una pista segons els seus creuaments. */
    record CurrentGate(TrackId trackId, UUID gateId) {}

    /**
     * Per a cada pista amb creuaments des de {@code since}, la porta del creuament més recent: els
     * creuaments es reemplacen en reprocessar, i una porta canviada deixa de tenir-ne (C§1.13).
     */
    List<CurrentGate> currentGates(Instant since);
}
