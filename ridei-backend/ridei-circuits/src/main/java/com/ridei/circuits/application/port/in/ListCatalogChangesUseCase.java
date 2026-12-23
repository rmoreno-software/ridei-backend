package com.ridei.circuits.application.port.in;

import com.ridei.circuits.application.CatalogChanges;

/** Registre de canvis del catàleg (C§1.4), per a sessions. */
public interface ListCatalogChangesUseCase {

    CatalogChanges list(long after, int limit);
}
