package com.ridei.sessions.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.ridei.sessions.application.port.in.BackfillEngineHoursUseCase;
import com.ridei.sessions.application.port.in.BackfillTrackRefsUseCase;
import com.ridei.sessions.domain.model.SessionId;

/**
 * En arrencar, com {@code LapSpeedBackfillRunner}: primer les referències de pista de les sessions
 * antigues (D10), després les hores inicials (R81), que les necessiten. Tots dos són idempotents.
 * Una sessió que falla (circuits no respon, per exemple) es registra i es reintenta en la propera
 * arrencada; no atura les altres ni l'arrencada.
 */
@Component
class StartupBackfillsRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupBackfillsRunner.class);

    private final BackfillTrackRefsUseCase trackRefs;
    private final BackfillEngineHoursUseCase engineHours;

    StartupBackfillsRunner(BackfillTrackRefsUseCase trackRefs, BackfillEngineHoursUseCase engineHours) {
        this.trackRefs = trackRefs;
        this.engineHours = engineHours;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        var pendingTracks = trackRefs.pending();
        if (!pendingTracks.isEmpty()) {
            int done = 0;
            for (SessionId id : pendingTracks) {
                try {
                    if (trackRefs.backfill(id)) done++;
                } catch (RuntimeException e) {
                    log.warn("Could not resolve the track of session {}", id.value(), e);
                }
            }
            log.info("Track resolved for {} of {} older sessions", done, pendingTracks.size());
        }
        var pendingHours = engineHours.pending();
        if (pendingHours.isEmpty()) return;
        int done = 0;
        for (SessionId id : pendingHours) {
            try {
                if (engineHours.backfill(id)) done++;
            } catch (RuntimeException e) {
                log.warn("Could not create the engine hours of session {}", id.value(), e);
            }
        }
        log.info("Engine hours created for {} of {} sessions", done, pendingHours.size());
    }
}
