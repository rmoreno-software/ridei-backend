package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.SetGateProposalsCommand;
import com.ridei.circuits.domain.model.Venue;

/** Activar o desactivar les propostes de porta (C§1.2, R58, R60). */
public interface SetGateProposalsUseCase {

    Venue setGateProposals(SetGateProposalsCommand command);
}
