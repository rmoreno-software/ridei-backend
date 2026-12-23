package com.ridei.sessions.application.port.in;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;

/** C§1.9, R58, R88: "Marcar porta aquí". */
public interface GateMarkUseCase {

    enum Orientation { MAJORITY, AS_SENT }

    /**
     * @param line la línia orientada {@code [esquerra, dreta]}: pel sentit majoritari, o pel de la
     *             sessió si no n'hi ha
     */
    record Preview(int crossingCount, boolean directionRequired, Gate line) {}

    /** @param line la línia que el pilot ha posat al mapa, en qualsevol ordre */
    Preview preview(RiderId riderId, SessionId sessionId, Gate line);

    Session mark(RiderId riderId, SessionId sessionId, Gate line, Orientation orientation);
}
