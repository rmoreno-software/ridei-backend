package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.PlaceGateCommand;
import com.ridei.circuits.domain.model.Venue;

/** L'administrador crea o mou la porta (C§1.2, R59): queda VERIFIED. */
public interface PlaceGateUseCase {

    Venue placeGate(PlaceGateCommand command);
}
