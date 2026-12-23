package com.ridei.sessions.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.ProcessQueuedSessionUseCase;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort.Job;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;

/**
 * Processa les feines de la cua d'una en una per pista (R79, pla §0.10), amb el catàleg del token de
 * servei. Qui el crida decideix si un error és transitori (circuits o identity no responen, o el
 * token de servei no s'accepta), perquè ho sap la infraestructura.
 */
public class SessionProcessingService implements ProcessQueuedSessionUseCase {

    private final ProcessingQueuePort queue;
    private final SessionRepositoryPort sessions;
    private final TelemetryRepositoryPort telemetry;
    private final SiteCatalogPort serviceCatalog;
    private final TrackReprocessor reprocessor;
    private final ProcessingSettings settings;
    private final Clock clock;

    public SessionProcessingService(
        ProcessingQueuePort queue, SessionRepositoryPort sessions, TelemetryRepositoryPort telemetry, SiteCatalogPort serviceCatalog,
        TrackReprocessor reprocessor, ProcessingSettings settings, Clock clock
    ) {
        this.queue = queue;
        this.sessions = sessions;
        this.telemetry = telemetry;
        this.serviceCatalog = serviceCatalog;
        this.reprocessor = reprocessor;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TrackId> tracksWithReadyJobs() {
        return queue.tracksWithReadyJobs(clock.instant());
    }

    @Override
    @Transactional
    public boolean processNext(TrackId trackId) {
        if (!queue.tryLockTrack(trackId)) return false;
        Optional<Job> next = queue.nextJob(trackId, clock.instant());
        if (next.isEmpty()) return false;
        Job job = next.get();
        try {
            Session session = sessions.findById(job.sessionId()).orElse(null);
            Telemetry samples = session == null ? null : telemetry.findBySessionId(session.id()).orElse(null);
            // Esborrada, o sense traça (R67): no hi ha res a fer.
            if (session != null && samples != null) {
                reprocessor.processNow(session, samples, reprocessor.venueOf(session, serviceCatalog));
            }
            queue.complete(job);
            return true;
        } catch (RuntimeException e) {
            throw new JobFailedException(job, e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(Job job, boolean transientFailure) {
        Instant now = clock.instant();
        if (transientFailure) {
            long backoff = Math.min(settings.retryMaxMillis(), 1_000L << Math.min(20, job.attempts()));
            queue.retry(job, now.plus(Duration.ofMillis(backoff)));
            return;
        }
        queue.park(job, now);
        sessions.findById(job.sessionId()).ifPresent(session -> {
            if (session.processingState() == ProcessingState.REPROCESSING) {
                session.reprocessingAbandoned();
                sessions.save(session);
            }
        });
    }
}
