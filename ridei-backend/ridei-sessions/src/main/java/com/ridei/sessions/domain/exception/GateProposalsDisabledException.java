package com.ridei.sessions.domain.exception;

/** Propostes desactivades a la pista (R58): 422 {@code GATE_PROPOSALS_DISABLED}. */
public class GateProposalsDisabledException extends RuntimeException {
    public GateProposalsDisabledException() {
        super("Gate proposals are disabled on this track");
    }
}
