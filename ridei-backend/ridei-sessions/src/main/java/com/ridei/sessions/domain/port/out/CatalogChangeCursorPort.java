package com.ridei.sessions.domain.port.out;

/** Últim {@code seq} del registre de canvis ja tractat (C§1.4). */
public interface CatalogChangeCursorPort {

    long lastSeq();

    void save(long lastSeq);
}
