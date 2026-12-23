package com.ridei.circuits.domain.model;

import java.util.UUID;

/**
 * Identificador del paddock, d'una àrea de pista o d'una porta. Es conserva quan l'element
 * s'arxiva i es recupera (R85).
 */
public record SiteElementId(UUID value) {

    public SiteElementId {
        if (value == null) throw new IllegalArgumentException("Id is required");
    }

    public static SiteElementId newId() {
        return new SiteElementId(UUID.randomUUID());
    }

    public static SiteElementId of(String value) {
        return new SiteElementId(UUID.fromString(value));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
