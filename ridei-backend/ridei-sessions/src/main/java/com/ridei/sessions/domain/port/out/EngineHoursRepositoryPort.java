package com.ridei.sessions.domain.port.out;

import java.util.List;

import com.ridei.sessions.domain.model.EngineHoursContribution;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;

/** Aportacions d'hores de motor (R50): una per sessió. */
public interface EngineHoursRepositoryPort {

    /** Crea o reemplaça l'aportació de la sessió. */
    void save(EngineHoursContribution contribution);

    void deleteBySession(SessionId sessionId);

    List<EngineHoursContribution> findByRider(RiderId riderId);

    /** Sessions que encara no tenen aportació (R81). */
    List<SessionId> findSessionsWithout();
}
