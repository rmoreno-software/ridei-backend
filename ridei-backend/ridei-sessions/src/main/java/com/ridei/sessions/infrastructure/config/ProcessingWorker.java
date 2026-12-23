package com.ridei.sessions.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ridei.sessions.application.port.in.ProcessQueuedSessionUseCase;
import com.ridei.sessions.application.port.in.ProcessQueuedSessionUseCase.JobFailedException;
import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.infrastructure.adapter.out.http.UpstreamUnauthorizedException;

/**
 * Cua per pista (pla §0.10): a cada volta, per a cada pista amb feines a punt, processa la més
 * antiga si n'obté el lock. Els errors es registren sense coordenades.
 */
@Component
class ProcessingWorker {

    private static final Logger log = LoggerFactory.getLogger(ProcessingWorker.class);

    private final ProcessQueuedSessionUseCase processing;

    ProcessingWorker(ProcessQueuedSessionUseCase processing) {
        this.processing = processing;
    }

    @Scheduled(fixedDelayString = "${sessions.processing.worker-delay:PT1S}")
    void run() {
        for (TrackId track : processing.tracksWithReadyJobs()) {
            try {
                while (processing.processNext(track)) {
                    // la següent de la mateixa pista, en una transacció nova
                }
            } catch (JobFailedException e) {
                boolean transientFailure = isTransient(e.getCause());
                if (transientFailure) {
                    log.warn("Processing job {} of session {} will be retried: {}", e.job().id(), e.job().sessionId().value(),
                        e.getCause().getMessage());
                } else {
                    log.error("Processing job {} of session {} parked", e.job().id(), e.job().sessionId().value(), e.getCause());
                }
                processing.recordFailure(e.job(), transientFailure);
            } catch (RuntimeException e) {
                log.warn("Processing queue of track {} failed: {}", track.value(), e.getMessage());
            }
        }
    }

    /** Circuits o identity no responen, o circuits no accepta el token de servei: es reintenta. */
    static boolean isTransient(Throwable cause) {
        return cause instanceof ExternalServiceUnavailableException || cause instanceof UpstreamUnauthorizedException;
    }
}
