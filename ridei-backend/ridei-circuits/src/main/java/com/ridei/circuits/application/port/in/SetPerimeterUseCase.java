package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.SetPerimeterCommand;
import com.ridei.circuits.domain.model.Venue;

/** Dibuixar o canviar el perímetre d'un recinte (C§1.2, R85). */
public interface SetPerimeterUseCase {

    Venue setPerimeter(SetPerimeterCommand command);
}
