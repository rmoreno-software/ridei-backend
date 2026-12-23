package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.PerimeterImpact;
import com.ridei.circuits.domain.model.VenueId;
import java.util.List;

/** Petició de {@code PUT …/perimeter} (C§1.2). */
public record SetPerimeterCommand(VenueId venueId, GeoPolygon polygon, boolean confirmPaddockArchive, List<PerimeterImpact.RestoreRef> restore) {

    public SetPerimeterCommand {
        restore = restore == null ? List.of() : List.copyOf(restore);
    }
}
