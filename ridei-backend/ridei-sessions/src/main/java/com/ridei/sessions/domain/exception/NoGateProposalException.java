package com.ridei.sessions.domain.exception;

/** La sessió no té proposta de porta: 409 {@code NO_GATE_PROPOSAL}. */
public class NoGateProposalException extends RuntimeException {
    public NoGateProposalException() {
        super("The session has no gate proposal");
    }
}
