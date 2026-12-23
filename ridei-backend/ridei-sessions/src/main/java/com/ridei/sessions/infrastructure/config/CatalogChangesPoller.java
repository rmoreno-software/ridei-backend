package com.ridei.sessions.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ridei.sessions.application.port.in.ConsumeCatalogChangesUseCase;

/**
 * Llegeix el registre de canvis de circuits cada {@code sessions.catalog-changes.poll-delay} (10 s
 * ⚙, C§1.15). Un lot per transacció; si circuits o identity no responen, ho registra i espera la
 * volta següent.
 */
@Component
class CatalogChangesPoller {

    private static final Logger log = LoggerFactory.getLogger(CatalogChangesPoller.class);
    /** Lots seguits com a màxim en una volta, perquè una cua llarga no la monopolitzi. */
    private static final int MAX_BATCHES_PER_RUN = 20;

    private final ConsumeCatalogChangesUseCase consumer;

    CatalogChangesPoller(ConsumeCatalogChangesUseCase consumer) {
        this.consumer = consumer;
    }

    @Scheduled(fixedDelayString = "${sessions.catalog-changes.poll-delay:PT10S}")
    void poll() {
        try {
            for (int i = 0; i < MAX_BATCHES_PER_RUN; i++) {
                if (consumer.consumeBatch() == 0) return;
            }
        } catch (RuntimeException e) {
            log.warn("Catalog changes not consumed, will retry: {}", e.getMessage());
        }
    }
}
