package com.ridei.circuits.domain.model;

/** Entrada desada al registre de canvis del catàleg (C§1.4). */
public record CatalogChangeEntry(long seq, CatalogChange change) {

    public CatalogChangeEntry {
        if (seq <= 0 || change == null) throw new IllegalArgumentException("Seq and change are required");
    }
}
