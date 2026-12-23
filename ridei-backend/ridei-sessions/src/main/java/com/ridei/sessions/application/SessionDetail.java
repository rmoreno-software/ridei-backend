package com.ridei.sessions.application;

import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackType;

/**
 * Detalle de una sesión (pantalla 05). El listado sigue con {@link SessionSummary}: no necesita
 * {@code hasStoredSamples} y así no consulta la telemetría de cada sesión.
 *
 * <p>{@link #gateProposal()} y {@link #gateMarking()} salen del contexto de la pista guardado al
 * procesar, sin llamar a circuits al leer (D11).
 *
 * @param personalBest          la mejor vuelta de la sesión es el récord del piloto con esa moto en ese trazado
 * @param hasStoredSamples      tiene muestras guardadas: se puede recalcular y pedir sus trazas (R27)
 * @param proposalDiscardedByMe el piloto descartó la propuesta de puerta y la puede recuperar (R58, C§1.8)
 * @param continuation          los enlaces de continuación que se pueden mostrar: solo a sesiones que existen y
 *                              son del mismo piloto, para que {@code continuesSessionId} no diga si un id existe (C§1.7)
 */
public record SessionDetail(
    Session session, boolean personalBest, boolean hasStoredSamples, boolean proposalDiscardedByMe, Continuation continuation
) {

    public enum GateMarkingReason { TRACK_HAS_GATE, PROPOSALS_DISABLED }

    /** @param reason {@code null} si {@code allowed} */
    public record GateMarking(boolean allowed, GateMarkingReason reason) {}

    public SessionDetail(Session session, boolean personalBest, boolean hasStoredSamples, boolean proposalDiscardedByMe) {
        this(session, personalBest, hasStoredSamples, proposalDiscardedByMe, session.continuation());
    }

    public SessionDetail(Session session, boolean personalBest, boolean hasStoredSamples) {
        this(session, personalBest, hasStoredSamples, false);
    }

    /** {@code null} si la pista tiene puerta, si las propuestas están desactivadas o si no hay ninguna (C§1.8). */
    public GateProposal gateProposal() {
        TrackContext context = session.processing().trackContext();
        if (context != null && (context.hasGate() || context.gateProposalsDisabled())) return null;
        return session.processing().gateProposal();
    }

    /** "Marcar puerta aquí" (R58); {@code null} si la sesión no es de una pista {@code TRAIL_NETWORK}. */
    public GateMarking gateMarking() {
        if (session.association().track() == null || session.association().track().type() != TrackType.TRAIL_NETWORK) return null;
        TrackContext context = session.processing().trackContext();
        if (context != null && context.gateProposalsDisabled()) return new GateMarking(false, GateMarkingReason.PROPOSALS_DISABLED);
        if (context != null && context.hasGate()) return new GateMarking(false, GateMarkingReason.TRACK_HAS_GATE);
        return new GateMarking(true, null);
    }
}
