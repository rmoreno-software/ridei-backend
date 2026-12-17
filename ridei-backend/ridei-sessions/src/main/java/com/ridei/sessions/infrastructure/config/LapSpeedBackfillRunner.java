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
 * {@code min_speed_kmh}/{@code max_speed_kmh} a NULL). Solo trata esas vueltas y <b>no vuelve a
 * cronometrar</b>: los tiempos no cambian (R14). Las vueltas que ya tienen rango, también las de
 * antes de la v0.3, se quedan como están hasta que el piloto recalcula (R25). Es idempotente:
 * cuando no queda ninguna no hace nada. Una sesión sin muestras o que falla se registra, no para
 * las demás ni el arranque y se reintenta en el siguiente (R15).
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
