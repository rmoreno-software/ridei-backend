package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.SetTrackAreaCommand;
import com.ridei.circuits.domain.model.Venue;

/** Dibuixar o canviar l'àrea d'una pista (C§1.2, R56). */
public interface SetTrackAreaUseCase {

    Venue setTrackArea(SetTrackAreaCommand command);
}
