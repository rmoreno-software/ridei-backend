package com.ridei.circuits.application;

import static com.ridei.circuits.domain.model.CatalogFixtures.PROPOSER;
import static com.ridei.circuits.domain.model.CatalogFixtures.track;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.ridei.circuits.PostgisIntegrationTest;
import com.ridei.circuits.application.port.in.CreateRiderGateUseCase;
import com.ridei.circuits.application.port.in.DeleteGateUseCase;
import com.ridei.circuits.application.port.in.GetReviewQueueUseCase;
import com.ridei.circuits.application.port.in.GetVenueDetailUseCase;
import com.ridei.circuits.application.port.in.ListCatalogChangesUseCase;
import com.ridei.circuits.application.port.in.ProposeVenueUseCase;
import com.ridei.circuits.application.port.in.RemovePaddockUseCase;
import com.ridei.circuits.application.port.in.RemoveTrackAreaUseCase;
import com.ridei.circuits.application.port.in.SetPaddockUseCase;
import com.ridei.circuits.application.port.in.SetPerimeterUseCase;
import com.ridei.circuits.application.port.in.SetTrackAreaUseCase;
import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeEntry;
import com.ridei.circuits.domain.model.CatalogChangeType;
import com.ridei.circuits.domain.model.CountryCode;
import com.ridei.circuits.domain.model.Discipline;
import com.ridei.circuits.domain.model.GateLine;
import com.ridei.circuits.domain.model.GateStatus;
import com.ridei.circuits.domain.model.GeoPoint;
import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.PageRequest;
import com.ridei.circuits.domain.model.ReviewItem;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.TrackType;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.model.VenueName;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;

/** Registre de canvis (pla D2) i persistència del perímetre, el paddock, les àrees i la porta, contra PostGIS. */
class CatalogChangeLogIT extends PostgisIntegrationTest {

    @Autowired CatalogChangeLogPort changeLog;
    @Autowired ListCatalogChangesUseCase listChanges;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProposeVenueUseCase proposeVenue;
    @Autowired GetVenueDetailUseCase getVenueDetail;
    @Autowired SetPerimeterUseCase setPerimeter;
    @Autowired SetPaddockUseCase setPaddock;
    @Autowired SetTrackAreaUseCase setTrackArea;
    @Autowired RemovePaddockUseCase removePaddock;
    @Autowired RemoveTrackAreaUseCase removeTrackArea;
    @Autowired CreateRiderGateUseCase createRiderGate;
    @Autowired DeleteGateUseCase deleteGate;
    @Autowired GetReviewQueueUseCase reviewQueue;

    private static GeoPoint offset(GeoPoint origin, double x, double y) {
        return GeoPoint.of(origin.latitude() + y / 111_195.0,
            origin.longitude() + x / (111_195.0 * Math.cos(Math.toRadians(origin.latitude()))));
    }

    private static GeoPolygon rect(GeoPoint origin, double x1, double y1, double x2, double y2) {
        return GeoPolygon.of(List.of(offset(origin, x1, y1), offset(origin, x2, y1), offset(origin, x2, y2), offset(origin, x1, y2)));
    }

    private long lastSeq() {
        Long seq = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) FROM catalog_change", Long.class);
        return seq != null ? seq : 0;
    }

    private static CatalogChange change(VenueId venue) {
        return new CatalogChange(CatalogChangeType.PERIMETER_CHANGED, venue, null, null, null, null, null, java.time.Instant.now());
    }

    @Test
    @DisplayName("Pla D2 — una segona transacció no agafa seq fins que la primera fa commit; un lector entremig no se'n salta cap")
    void seqFollowsCommitOrder() throws Exception {
        long before = lastSeq();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        CountDownLatch firstAppended = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        VenueId first = VenueId.newId();
        VenueId second = VenueId.newId();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> firstTx = pool.submit(() -> tx.executeWithoutResult(status -> {
                changeLog.lockChangeLog();
                changeLog.append(List.of(change(first)));
                firstAppended.countDown();
                await(releaseFirst);
            }));
            assertThat(firstAppended.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> secondTx = pool.submit(() -> tx.executeWithoutResult(status -> {
                changeLog.lockChangeLog();
                changeLog.append(List.of(change(second)));
            }));
            assertThatThrownBy(() -> secondTx.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            assertThat(listChanges.list(before, 1000).changes()).isEmpty();

            releaseFirst.countDown();
            firstTx.get(10, TimeUnit.SECONDS);
            secondTx.get(10, TimeUnit.SECONDS);
        } finally {
            releaseFirst.countDown();
            pool.shutdownNow();
        }

        List<CatalogChangeEntry> entries = listChanges.list(before, 1000).changes().stream()
            .filter(entry -> List.of(first, second).contains(entry.change().venueId())).toList();
        assertThat(entries).extracting(entry -> entry.change().venueId()).containsExactly(first, second);
        assertThat(entries.get(0).seq()).isLessThan(entries.get(1).seq());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("END-14 / END-11 / END-53 — perímetre, paddock, àrea i porta es desen i es tornen a llegir; esborrar la porta la treu; cada canvi deixa entrada")
    void sitesRoundTrip() {
        GeoPoint origin = somewhereInTheOcean();
        Venue venue = proposeVenue.propose(new ProposeVenueCommand(PROPOSER, VenueName.of("Enduro " + UUID.randomUUID()),
            CountryCode.of("PT"), origin, null, track(Discipline.ENDURO, "Corriols"), null, true)).venue();
        Track corriols = venue.activeTracks().get(0);
        assertThat(corriols.getType()).isEqualTo(TrackType.TRAIL_NETWORK);
        long before = lastSeq();
        GateLine line = GateLine.of(offset(origin, 0, 0), offset(origin, 12, 0));

        setPerimeter.setPerimeter(new SetPerimeterCommand(venue.getId(), rect(origin, -2000, -2000, 2000, 2000), false, List.of()));
        setPaddock.setPaddock(new SetPaddockCommand(venue.getId(), rect(origin, -60, -60, -10, -10)));
        setTrackArea.setTrackArea(new SetTrackAreaCommand(venue.getId(), corriols.getId(), rect(origin, 100, 100, 600, 600)));
        createRiderGate.createRiderGate(new CreateRiderGateCommand(venue.getId(), corriols.getId(), line));

        Venue loaded = getVenueDetail.get(venue.getId()).venue();
        Track loadedTrack = loaded.track(corriols.getId());
        assertThat(loaded.getPerimeter()).isEqualTo(rect(origin, -2000, -2000, 2000, 2000));
        assertThat(loaded.paddock()).map(p -> p.getPolygon()).contains(rect(origin, -60, -60, -10, -10));
        assertThat(loadedTrack.area()).isPresent();
        assertThat(loadedTrack.gate()).hasValueSatisfying(gate -> {
            assertThat(gate.getLine()).isEqualTo(line);
            assertThat(gate.getStatus()).isEqualTo(GateStatus.PENDING_REVIEW);
        });
        assertThat(reviewQueue.reviewQueue(new ReviewQueueQuery(venue.getId(), true, PageRequest.of(0, 20))).content())
            .extracting(ReviewItem::kind).containsExactly(ReviewItem.Kind.GATE_PENDING);

        deleteGate.deleteGate(new DeleteGateCommand(venue.getId(), corriols.getId(), false));
        assertThat(getVenueDetail.get(venue.getId()).venue().track(corriols.getId()).gate()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM track_gate WHERE track_id = ?", Long.class, corriols.getId().value()))
            .isZero();
        createRiderGate.createRiderGate(new CreateRiderGateCommand(venue.getId(), corriols.getId(), line));

        removePaddock.removePaddock(venue.getId());
        removeTrackArea.removeTrackArea(venue.getId(), corriols.getId());
        Venue afterRemovals = getVenueDetail.get(venue.getId()).venue();
        assertThat(afterRemovals.paddock()).isEmpty();
        assertThat(afterRemovals.getPaddocks()).isEmpty();
        assertThat(afterRemovals.track(corriols.getId()).getAreas()).isEmpty();

        assertThat(listChanges.list(before, 1000).changes()).extracting(entry -> entry.change().type()).containsExactly(
            CatalogChangeType.PERIMETER_CHANGED, CatalogChangeType.PADDOCK_CHANGED, CatalogChangeType.TRACK_AREA_CHANGED,
            CatalogChangeType.GATE_CREATED, CatalogChangeType.GATE_DELETED, CatalogChangeType.GATE_CREATED,
            CatalogChangeType.PADDOCK_CHANGED, CatalogChangeType.TRACK_AREA_CHANGED);
    }

    @Test
    @DisplayName("END-15 / END-89 — la base de dades no accepta dues portes actives a la mateixa pista (darrera barrera de R6)")
    void oneActiveGatePerTrack() {
        GeoPoint origin = somewhereInTheOcean();
        Venue venue = proposeVenue.propose(new ProposeVenueCommand(PROPOSER, VenueName.of("Enduro " + UUID.randomUUID()),
            CountryCode.of("PT"), origin, null, track(Discipline.ENDURO, "Corriols"), null, true)).venue();
        UUID trackId = venue.activeTracks().get(0).getId().value();
        String insert = "INSERT INTO track_gate (id, track_id, left_lat, left_lon, right_lat, right_lon, status, created_at)"
            + " VALUES (?, ?, 0, 0, 0, 0.0001, 'VERIFIED', now())";
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            jdbc.update(insert, UUID.randomUUID(), trackId);
            jdbc.update(insert, UUID.randomUUID(), trackId);
        })).isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
}
