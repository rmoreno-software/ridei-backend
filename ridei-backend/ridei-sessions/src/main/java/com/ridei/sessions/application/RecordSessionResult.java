package com.ridei.sessions.application;

import com.ridei.sessions.domain.model.Session;

/**
 * @param created {@code false} si la sesión ya se había subido (reintento idempotente, 200)
 * @param pending la pista estava ocupada: desada i encuada, encara {@code PENDING} (202, D2)
 */
public record RecordSessionResult(Session session, boolean created, boolean pending) {

    public RecordSessionResult(Session session, boolean created) {
        this(session, created, false);
    }
}
