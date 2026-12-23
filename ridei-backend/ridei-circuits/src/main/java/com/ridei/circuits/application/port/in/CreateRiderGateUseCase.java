package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.CreateRiderGateCommand;
import com.ridei.circuits.domain.model.Venue;

/** Porta d'un pilot, a petició de sessions (C§1.6, R8): queda PENDING_REVIEW. */
public interface CreateRiderGateUseCase {

    Venue createRiderGate(CreateRiderGateCommand command);
}
