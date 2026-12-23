package com.ridei.sessions.application.port.in;

/** El fa servir el {@code CatalogChangesPoller} (C§1.4, C§1.15). */
public interface ConsumeCatalogChangesUseCase {

    /**
     * Llegeix un lot després del cursor, l'aplica i avança el cursor, tot en una transacció.
     *
     * @return el nombre d'entrades tractades; 0 si el registre no té res de nou
     */
    int consumeBatch();
}
