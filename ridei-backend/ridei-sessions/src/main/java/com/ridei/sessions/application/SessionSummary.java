package com.ridei.sessions.application;

import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.Session;

/**
 * @param personalBest la mejor vuelta de la sesión es el récord del piloto con esa moto en ese trazado
 * @param continuation los enlaces de continuación que se pueden mostrar: solo a sesiones que existen y
 *                     son del mismo piloto (C§1.7, C§1.8)
 */
public record SessionSummary(Session session, boolean personalBest, Continuation continuation) {

    public SessionSummary(Session session, boolean personalBest) {
        this(session, personalBest, session.continuation());
    }
}
