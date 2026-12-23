package com.ridei.sessions.domain.port.out;

import java.util.List;

import com.ridei.sessions.domain.model.CatalogChange;

/** {@code GET /api/v1/circuits/internal/catalog-changes} amb el token de servei (C§1.4). */
public interface CatalogChangesPort {

    record Batch(List<CatalogChange> changes, long lastSeq) {
        public Batch {
            changes = List.copyOf(changes);
        }
    }

    /** @throws com.ridei.sessions.domain.exception.ExternalServiceUnavailableException si circuits no respon */
    Batch read(long after, int limit);
}
