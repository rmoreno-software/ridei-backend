package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.DeleteGateCommand;
import com.ridei.circuits.domain.model.Venue;

/** Esborrar la porta (C§1.2, R60). */
public interface DeleteGateUseCase {

    Venue deleteGate(DeleteGateCommand command);
}
