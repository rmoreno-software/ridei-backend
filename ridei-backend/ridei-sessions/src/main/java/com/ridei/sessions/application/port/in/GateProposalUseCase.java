package com.ridei.sessions.application.port.in;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;

/** C§1.9: confirmar o descartar la proposta de porta d'una sessió de xarxa. */
public interface GateProposalUseCase {

    /** @param movedLine la línia moguda pel pilot, amb la mateixa orientació; {@code null}: la proposta tal qual */
    Session confirm(RiderId riderId, SessionId sessionId, Gate movedLine);

    Session discard(RiderId riderId, SessionId sessionId, GateDiscardReason reason);
}
