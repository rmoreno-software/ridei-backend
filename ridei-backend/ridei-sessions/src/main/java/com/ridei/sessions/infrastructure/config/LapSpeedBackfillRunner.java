package com.ridei.sessions.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.ridei.sessions.application.port.in.BackfillLapSpeedsUseCase;
import com.ridei.sessions.domain.model.SessionId;

/**
 * Al arrancar, rellena la velocidad de las vueltas guardadas antes de la V3 (columnas
 * {@code min_speed_kmh}/{@code max_speed_kmh} a NULL). Es idempotente: cuando no queda ninguna
 * no hace nada. Un fallo en una sesión se registra y no para las demás ni el arranque.
 */
@Component
class LapSpeedBackfillRunner {

    private static final Logger log = LoggerFactory.getLogger(LapSpeedBackfillRunner.class);

    private final BackfillLapSpeedsUseCase backfill;

    LapSpeedBackfillRunner(BackfillLapSpeedsUseCase backfill) {
        this.backfill = backfill;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        var pending = backfill.pending();
        if (pending.isEmpty()) return;
        log.info("Rellenando la velocidad de {} sesiones antiguas", pending.size());
        int done = 0;
        for (SessionId id : pending) {
            try {
                if (backfill.backfill(id)) done++;
            } catch (RuntimeException e) {
                log.warn("No se pudo rellenar la velocidad de la sesión {}", id.value(), e);
            }
        }
        log.info("Velocidad rellenada en {} de {} sesiones", done, pending.size());
    }
}
