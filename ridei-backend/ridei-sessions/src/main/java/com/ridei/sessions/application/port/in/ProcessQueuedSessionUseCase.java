package com.ridei.sessions.application.port.in;

import java.util.List;

import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort.Job;

/** El fa servir el {@code ProcessingWorker} (pla §0.10). */
public interface ProcessQueuedSessionUseCase {

    /** Pistes amb alguna feina a punt. */
    List<TrackId> tracksWithReadyJobs();

    /**
     * Processa la feina més antiga de la pista, si n'obté el lock, i la tanca a la mateixa transacció.
     *
     * @return {@code false} si la pista estava ocupada o no tenia cap feina a punt
     * @throws JobFailedException si el processament falla (la transacció es desfà)
     */
    boolean processNext(TrackId trackId);

    /**
     * Desa, en una transacció nova, el reintent amb espera (error transitori: la feina es queda la
     * primera de la pista) o l'aparcament (la resta: la pista continua). Una sessió aparcada en
     * {@code REPROCESSING} torna a {@code PROCESSED}, amb els resultats que ja tenia.
     */
    void recordFailure(Job job, boolean transientFailure);

    final class JobFailedException extends RuntimeException {
        private final transient Job job;

        public JobFailedException(Job job, Throwable cause) {
            super("Processing job " + job.id() + " failed", cause);
            this.job = job;
        }

        public Job job() {
            return job;
        }
    }
}
