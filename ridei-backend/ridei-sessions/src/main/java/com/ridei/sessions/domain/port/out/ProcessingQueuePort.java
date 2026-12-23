package com.ridei.sessions.domain.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;

/**
 * Cua de processament per pista (R79, D2, pla §0.10): una sola sessió alhora per pista. Les pujades,
 * en ordre d'arribada; els reprocessaments, en ordre de gravació.
 */
public interface ProcessingQueuePort {

    enum Kind { UPLOAD, REPROCESS }

    record Job(long id, SessionId sessionId, TrackId trackId, Kind kind, int attempts) {}

    /** Lock de la pista fins al final de la transacció ({@code pg_try_advisory_xact_lock}). */
    boolean tryLockTrack(TrackId trackId);

    /** Hi ha feines pendents (no aparcades) per a la pista. */
    boolean hasPending(TrackId trackId);

    void enqueueUpload(SessionId sessionId, TrackId trackId, Instant now);

    /** Si la sessió ja té un reprocessament pendent, no n'encua cap altre. */
    void enqueueReprocess(SessionId sessionId, TrackId trackId, Instant sessionStartedAt, Instant now);

    /** Pistes amb alguna feina a punt ({@code not_before ≤ now}, no aparcada). */
    List<TrackId> tracksWithReadyJobs(Instant now);

    /** La feina més antiga de la pista, si és a punt; amb el lock de la pista ja pres. */
    Optional<Job> nextJob(TrackId trackId, Instant now);

    void complete(Job job);

    /** Error transitori: la feina es queda la primera de la pista fins a {@code notBefore}. */
    void retry(Job job, Instant notBefore);

    /** Error de programació: la feina s'aparca i la pista continua. */
    void park(Job job, Instant now);
}
