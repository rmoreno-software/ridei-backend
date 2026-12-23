package com.ridei.sessions.application.port.in;

import java.util.List;

import com.ridei.sessions.domain.model.SessionId;

/** D10: la pista, la disciplina i el tipus de les sessions anteriors a la feature, a partir del traçat. */
public interface BackfillTrackRefsUseCase {

    List<SessionId> pending();

    /** @return {@code true} si s'ha resolt; {@code false} si el traçat ja no és al catàleg (es reintenta en arrencar) */
    boolean backfill(SessionId sessionId);
}
