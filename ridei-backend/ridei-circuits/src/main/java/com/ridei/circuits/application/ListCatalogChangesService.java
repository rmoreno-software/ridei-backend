package com.ridei.circuits.application;

import java.util.List;

import com.ridei.circuits.application.port.in.ListCatalogChangesUseCase;
import com.ridei.circuits.domain.model.CatalogChangeEntry;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;

/** Registre de canvis del catàleg (C§1.4). Lectura: {@code after} ≥ 0 i {@code limit} d'1 a 1.000. */
public class ListCatalogChangesService implements ListCatalogChangesUseCase {

    public static final int MAX_LIMIT = 1000;

    private final CatalogChangeLogPort changeLog;

    public ListCatalogChangesService(CatalogChangeLogPort changeLog) {
        this.changeLog = changeLog;
    }

    @Override
    public CatalogChanges list(long after, int limit) {
        if (after < 0) throw new IllegalArgumentException("after must be zero or positive");
        if (limit < 1 || limit > MAX_LIMIT) throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        List<CatalogChangeEntry> changes = changeLog.read(after, limit);
        long lastSeq = changes.isEmpty() ? after : changes.get(changes.size() - 1).seq();
        return new CatalogChanges(changes, lastSeq);
    }
}
