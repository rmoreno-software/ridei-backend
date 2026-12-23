package com.ridei.sessions.application.port.in;

import java.util.List;

import com.ridei.sessions.domain.model.SessionId;

/** R81 (C§1.15): l'aportació d'hores de cada sessió GPS existent, una sola vegada. */
public interface BackfillEngineHoursUseCase {

    /** Sessions sense aportació. */
    List<SessionId> pending();

    /** @return {@code true} si s'ha creat; {@code false} si encara s'ha d'esperar D10 o ja en té */
    boolean backfill(SessionId sessionId);
}
