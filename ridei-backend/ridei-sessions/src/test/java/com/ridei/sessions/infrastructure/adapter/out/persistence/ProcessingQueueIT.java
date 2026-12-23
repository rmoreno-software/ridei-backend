package com.ridei.sessions.infrastructure.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.ridei.sessions.SessionsIntegrationTest;
import com.ridei.sessions.domain.SpeedFixture;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort.Job;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;

/** Cua per pista (R79, pla §0.10) contra Postgres: el lock d'assessorament i l'ordre de les feines. */
class ProcessingQueueIT extends SessionsIntegrationTest {

    private static final RiderId ROGER = RiderId.of("00000000-0000-4000-8000-0000000000a1");
    private static final MotorbikeSnapshot R6 = new MotorbikeSnapshot(
        MotorbikeId.of("40000000-0000-4000-8000-000000000001"), "Yamaha R6", "SPORT", "ASPHALT");
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

    @Autowired ProcessingQueuePort queue;
    @Autowired SessionRepositoryPort sessions;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("END-100 — mentre una transacció té la pista, una altra no la pot agafar; una altra pista, sí")
    void oneSessionAtATimePerTrack() throws Exception {
        TrackId track = TrackId.of(UUID.randomUUID());
        TrackId other = TrackId.of(UUID.randomUUID());
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(() -> tx().execute(status -> {
            boolean got = queue.tryLockTrack(track);
            locked.countDown();
            await(release);
            return got;
        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(lock(track)).isFalse();
        assertThat(lock(other)).isTrue();

        release.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
        assertThat(lock(track)).isTrue();
    }

    @Test
    @DisplayName("END-100 — pujades per ordre d'arribada; un reintent bloqueja la pista; una feina aparcada la deixa continuar")
    void jobsKeepTheirOrder() {
        TrackId track = TrackId.of(UUID.randomUUID());
        SessionId first = stored();
        SessionId second = stored();
        SessionId reprocessed = stored();
        tx().executeWithoutResult(status -> {
            queue.enqueueUpload(first, track, NOW);
            queue.enqueueUpload(second, track, NOW);
            queue.enqueueReprocess(reprocessed, track, NOW.minus(30, ChronoUnit.DAYS), NOW);
            queue.enqueueReprocess(reprocessed, track, NOW.minus(30, ChronoUnit.DAYS), NOW);
            // Ja té una pujada pendent: no s'hi encua cap reprocessament.
            queue.enqueueReprocess(first, track, NOW.minus(1, ChronoUnit.DAYS), NOW);
        });

        Job job = next(track, NOW);
        assertThat(job.sessionId()).isEqualTo(first);
        assertThat(job.kind()).isEqualTo(ProcessingQueuePort.Kind.UPLOAD);
        tx().executeWithoutResult(status -> queue.complete(job));

        Job retried = next(track, NOW);
        assertThat(retried.sessionId()).isEqualTo(second);
        tx().executeWithoutResult(status -> queue.retry(retried, NOW.plusSeconds(60)));
        // La pista surt com a "a punt" (el reprocessament ho és), però espera la primera feina (R79).
        Optional<Job> waiting = tx().execute(status -> queue.nextJob(track, NOW));
        assertThat(waiting).isEmpty();

        Job again = next(track, NOW.plusSeconds(61));
        assertThat(again.sessionId()).isEqualTo(second);
        assertThat(again.attempts()).isEqualTo(1);
        tx().executeWithoutResult(status -> queue.park(again, NOW.plusSeconds(61)));

        Job last = next(track, NOW.plusSeconds(61));
        assertThat(last.sessionId()).isEqualTo(reprocessed);
        assertThat(last.kind()).isEqualTo(ProcessingQueuePort.Kind.REPROCESS);
        tx().executeWithoutResult(status -> queue.complete(last));
        Boolean pending = tx().execute(status -> queue.hasPending(track));
        assertThat(pending).isFalse();
    }

    private boolean lock(TrackId track) {
        Boolean locked = tx().execute(status -> queue.tryLockTrack(track));
        return Boolean.TRUE.equals(locked);
    }

    private Job next(TrackId track, Instant now) {
        return tx().execute(status -> queue.nextJob(track, now)).orElseThrow();
    }

    private SessionId stored() {
        SessionId id = SessionId.of(UUID.randomUUID());
        Instant start = NOW.minus(1, ChronoUnit.DAYS);
        tx().executeWithoutResult(status -> sessions.save(Session.reconstitute(id, ROGER, SpeedFixture.LAYOUT, R6, "Tanda",
            Conditions.UNKNOWN, null, null, start, start.plusSeconds(1_800), LapTiming.NONE, start, start)));
        return id;
    }

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactionManager);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
