package com.ridei.circuits.domain.port.out;

import java.util.List;

import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeEntry;

/**
 * Registre de canvis del catàleg (C§1.4), que sessions llegeix en segon pla. Pla D2: els
 * {@code seq} s'assignen en ordre de confirmació. Cada cas d'ús d'escriptura crida
 * {@link #lockChangeLog()} al començament (abans de carregar cap recinte) i manté el lock fins al
 * commit; {@link #append} també el pren (és reentrant), per si de cas.
 */
public interface CatalogChangeLogPort {

    void lockChangeLog();

    /** A la transacció en curs. */
    void append(List<CatalogChange> changes);

    /** Entrades amb {@code seq > after}, en ordre de {@code seq}. */
    List<CatalogChangeEntry> read(long after, int limit);
}
