package com.ridei.circuits.application;

import java.util.ArrayList;
import java.util.List;

import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeEntry;
import com.ridei.circuits.domain.model.CatalogChangeType;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;

/** Doble del registre de canvis: guarda les entrades i compta els locks (pla D2). */
class InMemoryCatalogChangeLog implements CatalogChangeLogPort {

    final List<CatalogChangeEntry> entries = new ArrayList<>();
    int locks;

    @Override
    public void lockChangeLog() {
        locks++;
    }

    @Override
    public void append(List<CatalogChange> changes) {
        for (CatalogChange change : changes) entries.add(new CatalogChangeEntry(entries.size() + 1L, change));
    }

    @Override
    public List<CatalogChangeEntry> read(long after, int limit) {
        return entries.stream().filter(entry -> entry.seq() > after).limit(limit).toList();
    }

    List<CatalogChangeType> types() {
        return entries.stream().map(entry -> entry.change().type()).toList();
    }
}
