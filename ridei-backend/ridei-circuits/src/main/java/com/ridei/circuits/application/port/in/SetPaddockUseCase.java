package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.SetPaddockCommand;
import com.ridei.circuits.domain.model.Venue;

/** Dibuixar o canviar el paddock (C§1.2, R5). */
public interface SetPaddockUseCase {

    Venue setPaddock(SetPaddockCommand command);
}
