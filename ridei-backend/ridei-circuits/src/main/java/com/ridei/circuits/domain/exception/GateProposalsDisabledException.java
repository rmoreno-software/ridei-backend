package com.ridei.circuits.domain.exception;

/** 422 GATE_PROPOSALS_DISABLED: "No proposar-ne cap més" (R58, END-87 a). */
public class GateProposalsDisabledException extends RuntimeException {
    public GateProposalsDisabledException() {
        super("Gate proposals are disabled for this track");
    }
}
