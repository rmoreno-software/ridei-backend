package com.ridei.circuits.application;

import com.ridei.circuits.domain.model.CatalogChangeEntry;
import java.util.List;

/** Pàgina del registre de canvis (C§1.4): {@code lastSeq} és el de l'última entrada, o {@code after} si és buida. */
public record CatalogChanges(List<CatalogChangeEntry> changes, long lastSeq) {

    public CatalogChanges {
        changes = List.copyOf(changes);
    }
}
