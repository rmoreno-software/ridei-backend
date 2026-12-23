package com.ridei.sessions.domain.model;

/**
 * El que el detall d'una sessió de xarxa necessita de la pista per decidir {@code gateMarking}
 * sense cridar circuits en llegir (C§1.8, D11). Es desa en processar; només a les pistes
 * {@code TRAIL_NETWORK}.
 */
public record TrackContext(boolean hasGate, boolean gateProposalsDisabled) {}
