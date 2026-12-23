package com.ridei.sessions.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.ridei.sessions.domain.model.CatalogMerge;
import com.ridei.sessions.domain.model.EngineHoursContribution;
import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.GateFlipDismissal;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.domain.port.out.CatalogMergePort;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;
import com.ridei.sessions.domain.port.out.GaragePort;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort.CurrentGate;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.GateFlipDismissalRepositoryPort;
import com.ridei.sessions.domain.port.out.NoticeRepositoryPort;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;

/**
 * Ports en memòria per als tests d'aplicació (pla §1.4, {@code SessionUseCasesTest}): catàleg
 * canviable, cua, hores, avisos, porta i fusions. El rellotge és fix.
 */
final class ProcessingTestKit {

    static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();

    final InMemoryQueue queue = new InMemoryQueue();
    final InMemoryEngineHours engineHours = new InMemoryEngineHours();
    final InMemoryNotices notices = new InMemoryNotices();
    final InMemoryGates gates = new InMemoryGates();
    final InMemoryMerges merges = new InMemoryMerges();
    final FakeSiteCatalog catalog;
    final SessionRepositoryPort sessions;
    final TelemetryRepositoryPort telemetry;
    final Clock clock;
    final TrackReprocessor reprocessor;

    ProcessingTestKit(SessionRepositoryPort sessions, TelemetryRepositoryPort telemetry, FakeSiteCatalog catalog, Clock clock) {
        this.sessions = sessions;
        this.telemetry = telemetry;
        this.catalog = catalog;
        this.clock = clock;
        this.reprocessor = new TrackReprocessor(sessions, telemetry, queue, engineHours, gates, gates, SETTINGS, clock);
    }

    RecordSessionService recordService(GaragePort garage) {
        return new RecordSessionService(sessions, telemetry, catalog, merges, garage, notices, reprocessor, SETTINGS, clock);
    }

    SessionProcessingService processingService(com.ridei.sessions.domain.port.out.SiteCatalogPort serviceCatalog) {
        return new SessionProcessingService(queue, sessions, telemetry, serviceCatalog, reprocessor, SETTINGS, clock);
    }

    final FakeChanges changes = new FakeChanges();
    final InMemoryCursor cursor = new InMemoryCursor();

    final FakeGateWriter gateWriter = new FakeGateWriter();

    GateProposalService gateProposalService() {
        return new GateProposalService(sessions, gates, gateWriter, reprocessor, clock);
    }

    GateMarkService gateMarkService() {
        return new GateMarkService(sessions, telemetry, gateWriter, reprocessor, SETTINGS);
    }

    ChangeAssociationService changeAssociationService() {
        return new ChangeAssociationService(sessions, telemetry, catalog, reprocessor, clock);
    }

    SessionsAdminService adminService() {
        return new SessionsAdminService(sessions, gates, gates, gates, catalog, SETTINGS, clock);
    }

    CatalogChangesConsumer consumer() {
        return new CatalogChangesConsumer(changes, cursor, sessions, telemetry, catalog, merges, notices, reprocessor, SETTINGS, clock);
    }

    ManageSessionService manageService() {
        return new ManageSessionService(sessions, telemetry, catalog, merges, notices, reprocessor, engineHours, SETTINGS, clock);
    }

    // ── Catàleg ─────────────────────────────────────────────────────────────────────────

    /** Recintes fixos, o fets a partir dels traçats d'avui (per als tests anteriors a la feature). */
    static final class FakeSiteCatalog implements SiteCatalogPort {
        private final Supplier<Collection<SiteVenue>> venues;
        boolean mustNotBeCalled;

        FakeSiteCatalog(Supplier<Collection<SiteVenue>> venues) {
            this.venues = venues;
        }

        static FakeSiteCatalog of(SiteVenue... venues) {
            Map<VenueId, SiteVenue> byId = new LinkedHashMap<>();
            for (SiteVenue venue : venues) byId.put(venue.id(), venue);
            return new FakeSiteCatalog(byId::values);
        }

        /** Una pista de circuit tancat per traçat, amb la pista que diu el snapshot. */
        static FakeSiteCatalog fromLayouts(Supplier<Collection<LayoutSnapshot>> layouts) {
            return new FakeSiteCatalog(() -> {
                Map<VenueId, List<LayoutSnapshot>> byVenue = new LinkedHashMap<>();
                for (LayoutSnapshot layout : layouts.get()) byVenue.computeIfAbsent(layout.venueId(), v -> new ArrayList<>()).add(layout);
                List<SiteVenue> venues = new ArrayList<>();
                byVenue.forEach((venueId, snapshots) -> {
                    Map<String, List<SiteLayout>> byTrack = new LinkedHashMap<>();
                    for (LayoutSnapshot s : snapshots) {
                        byTrack.computeIfAbsent(s.trackName() != null ? s.trackName() : "Pista", t -> new ArrayList<>())
                            .add(new SiteLayout(s.layoutId(), s.layoutName(), false, s.geometry()));
                    }
                    List<SiteTrack> tracks = new ArrayList<>();
                    byTrack.forEach((name, siteLayouts) -> tracks.add(new SiteTrack(
                        new TrackRef(trackIdOf(venueId, name), name, "ROAD_RACING", TrackType.CLOSED_CIRCUIT), null, null, false, siteLayouts)));
                    LayoutSnapshot first = snapshots.get(0);
                    GeoPoint pin = first.geometry().path().get(0);
                    venues.add(new SiteVenue(new VenueRef(venueId, first.venueName()), pin, null, null, tracks));
                });
                return venues;
            });
        }

        static TrackId trackIdOf(VenueId venue, String trackName) {
            return TrackId.of(UUID.nameUUIDFromBytes((venue.value() + "/" + trackName).getBytes(StandardCharsets.UTF_8)));
        }

        @Override
        public Optional<SiteVenue> findSite(VenueId venueId) {
            if (mustNotBeCalled) throw new AssertionError("circuits must not be called");
            return venues.get().stream().filter(v -> v.id().equals(venueId)).findFirst();
        }

        @Override
        public List<SiteVenue> findNearby(GeoPoint center, double radiusKm) {
            if (mustNotBeCalled) throw new AssertionError("circuits must not be called");
            return List.copyOf(venues.get());
        }
    }

    // ── Porta (C§1.6) ───────────────────────────────────────────────────────────────────

    /** Circuits: una sola porta per pista (409), i 422 si les propostes estan desactivades. */
    static final class FakeGateWriter implements com.ridei.sessions.domain.port.out.GateWriterPort {
        final Map<TrackId, com.ridei.sessions.domain.model.Gate> created = new LinkedHashMap<>();
        final java.util.Set<TrackId> proposalsDisabled = new java.util.HashSet<>();

        @Override
        public void createRiderGate(VenueId venueId, TrackId trackId, com.ridei.sessions.domain.model.Gate line) {
            if (proposalsDisabled.contains(trackId)) throw new com.ridei.sessions.domain.exception.GateProposalsDisabledException();
            if (created.containsKey(trackId)) throw new com.ridei.sessions.domain.exception.GateAlreadyExistsException();
            created.put(trackId, line);
        }
    }

    // ── Registre de canvis ──────────────────────────────────────────────────────────────

    static final class FakeChanges implements com.ridei.sessions.domain.port.out.CatalogChangesPort {
        final List<com.ridei.sessions.domain.model.CatalogChange> log = new ArrayList<>();
        RuntimeException failure;

        @Override
        public Batch read(long after, int limit) {
            if (failure != null) throw failure;
            List<com.ridei.sessions.domain.model.CatalogChange> page = log.stream().filter(c -> c.seq() > after).limit(limit).toList();
            return new Batch(page, page.isEmpty() ? after : page.get(page.size() - 1).seq());
        }
    }

    static final class InMemoryCursor implements com.ridei.sessions.domain.port.out.CatalogChangeCursorPort {
        long lastSeq;

        @Override
        public long lastSeq() {
            return lastSeq;
        }

        @Override
        public void save(long value) {
            lastSeq = value;
        }
    }

    // ── Cua ─────────────────────────────────────────────────────────────────────────────

    /** Cua en memòria; {@code busy} simula una pista amb el lock pres per una altra petició. */
    static final class InMemoryQueue implements ProcessingQueuePort {
        final List<Job> jobs = new ArrayList<>();
        final java.util.Set<TrackId> busy = new java.util.HashSet<>();
        final List<Job> parked = new ArrayList<>();
        private final Map<Long, Instant> notBefore = new HashMap<>();
        private final Map<Long, Long> orderKey = new HashMap<>();
        private long nextId = 1;

        @Override
        public boolean tryLockTrack(TrackId trackId) {
            return !busy.contains(trackId);
        }

        @Override
        public boolean hasPending(TrackId trackId) {
            return jobs.stream().anyMatch(j -> j.trackId().equals(trackId));
        }

        @Override
        public void enqueueUpload(SessionId sessionId, TrackId trackId, Instant now) {
            long id = nextId++;
            jobs.add(new Job(id, sessionId, trackId, Kind.UPLOAD, 0));
            notBefore.put(id, now);
            orderKey.put(id, id);
        }

        @Override
        public void enqueueReprocess(SessionId sessionId, TrackId trackId, Instant sessionStartedAt, Instant now) {
            if (jobs.stream().anyMatch(j -> j.sessionId().equals(sessionId))) return;
            long id = nextId++;
            jobs.add(new Job(id, sessionId, trackId, Kind.REPROCESS, 0));
            notBefore.put(id, now);
            orderKey.put(id, sessionStartedAt.toEpochMilli());
        }

        @Override
        public List<TrackId> tracksWithReadyJobs(Instant now) {
            return jobs.stream().filter(j -> !notBefore.get(j.id()).isAfter(now)).map(Job::trackId).distinct().toList();
        }

        @Override
        public Optional<Job> nextJob(TrackId trackId, Instant now) {
            return jobs.stream().filter(j -> j.trackId().equals(trackId))
                .min(java.util.Comparator.comparingLong((Job j) -> orderKey.get(j.id())).thenComparingLong(Job::id))
                .filter(j -> !notBefore.get(j.id()).isAfter(now));
        }

        @Override
        public void complete(Job job) {
            jobs.removeIf(j -> j.id() == job.id());
        }

        @Override
        public void retry(Job job, Instant at) {
            int index = indexOf(job);
            Job current = jobs.get(index);
            jobs.set(index, new Job(current.id(), current.sessionId(), current.trackId(), current.kind(), current.attempts() + 1));
            notBefore.put(job.id(), at);
        }

        @Override
        public void park(Job job, Instant now) {
            jobs.removeIf(j -> j.id() == job.id());
            parked.add(job);
        }

        private int indexOf(Job job) {
            for (int i = 0; i < jobs.size(); i++) if (jobs.get(i).id() == job.id()) return i;
            throw new IllegalArgumentException("Unknown job");
        }
    }

    // ── Hores, avisos, porta i fusions ──────────────────────────────────────────────────

    static final class InMemoryEngineHours implements EngineHoursRepositoryPort {
        final Map<SessionId, EngineHoursContribution> store = new LinkedHashMap<>();
        final List<SessionId> sessionsWithout = new ArrayList<>();

        @Override
        public void save(EngineHoursContribution contribution) {
            store.put(contribution.sessionId(), contribution);
        }

        @Override
        public void deleteBySession(SessionId sessionId) {
            store.remove(sessionId);
        }

        @Override
        public List<EngineHoursContribution> findByRider(RiderId riderId) {
            return store.values().stream().filter(c -> c.riderId().equals(riderId)).toList();
        }

        @Override
        public List<SessionId> findSessionsWithout() {
            return List.copyOf(sessionsWithout);
        }
    }

    static final class InMemoryNotices implements NoticeRepositoryPort {
        final Map<UUID, Notice> store = new LinkedHashMap<>();

        @Override
        public void save(Notice notice) {
            store.put(notice.id(), notice);
        }

        @Override
        public Optional<Notice> findById(UUID id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public List<Notice> findUnreadByRider(RiderId riderId) {
            List<Notice> unread = new ArrayList<>(store.values().stream()
                .filter(n -> n.riderId().equals(riderId) && n.acknowledgedAt() == null).toList());
            unread.sort(java.util.Comparator.comparing(Notice::createdAt).reversed());
            return unread;
        }

        @Override
        public Optional<Notice> findLayoutsAvailable(RiderId riderId, LayoutId layoutId) {
            return store.values().stream()
                .filter(n -> n.type() == NoticeType.LAYOUTS_AVAILABLE && n.riderId().equals(riderId) && layoutId.equals(n.layoutId()))
                .findFirst();
        }

        List<Notice> ofType(NoticeType type) {
            return store.values().stream().filter(n -> n.type() == type).toList();
        }
    }

    static final class InMemoryGates implements GateDiscardRepositoryPort, GateCrossingRepositoryPort, GateFlipDismissalRepositoryPort {
        final List<GateDiscard> discards = new ArrayList<>();
        final Map<SessionId, List<GateCrossingRecord>> crossings = new LinkedHashMap<>();
        final Map<TrackId, GateFlipDismissal> dismissals = new HashMap<>();

        @Override
        public void save(GateDiscard discard) {
            boolean exists = discards.stream().anyMatch(d -> d.trackId().equals(discard.trackId()) && d.riderId().equals(discard.riderId())
                && d.proposalKey().equals(discard.proposalKey()) && d.reason() == discard.reason());
            if (!exists) discards.add(discard);
        }

        @Override
        public List<GateDiscard> findByTrackAndRider(TrackId trackId, RiderId riderId) {
            return discards.stream().filter(d -> d.trackId().equals(trackId) && d.riderId().equals(riderId)).toList();
        }

        @Override
        public List<GateDiscard> findByTrack(TrackId trackId, Instant since) {
            return discards.stream().filter(d -> d.trackId().equals(trackId) && !d.discardedAt().isBefore(since)).toList();
        }

        @Override
        public List<TrackId> tracksWithNotTheStartDiscards() {
            return discards.stream().filter(d -> d.reason() == com.ridei.sessions.domain.model.GateDiscardReason.NOT_THE_START)
                .map(GateDiscard::trackId).distinct().toList();
        }

        @Override
        public List<CurrentGate> currentGates(Instant since) {
            Map<TrackId, GateCrossingRecord> latest = new LinkedHashMap<>();
            crossings.values().stream().flatMap(List::stream).filter(c -> !c.crossedAt().isBefore(since)).forEach(c ->
                latest.merge(c.trackId(), c, (a, b) -> b.crossedAt().isAfter(a.crossedAt()) ? b : a));
            return latest.values().stream().map(c -> new CurrentGate(c.trackId(), c.gateId())).toList();
        }

        @Override
        public void deleteByTrack(TrackId trackId) {
            discards.removeIf(d -> d.trackId().equals(trackId));
        }

        @Override
        public void replaceForSession(SessionId sessionId, List<GateCrossingRecord> records) {
            crossings.put(sessionId, List.copyOf(records));
        }

        @Override
        public List<GateCrossingRecord> findByGate(TrackId trackId, UUID gateId, Instant since) {
            return crossings.values().stream().flatMap(List::stream)
                .filter(c -> c.trackId().equals(trackId) && c.gateId().equals(gateId) && !c.crossedAt().isBefore(since)).toList();
        }

        @Override
        public void save(GateFlipDismissal dismissal) {
            dismissals.put(dismissal.trackId(), dismissal);
        }

        @Override
        public Optional<GateFlipDismissal> find(TrackId trackId, UUID gateId) {
            return Optional.ofNullable(dismissals.get(trackId)).filter(d -> d.gateId().equals(gateId));
        }

        @Override
        public void deleteDismissalsByTrack(TrackId trackId) {
            dismissals.remove(trackId);
        }
    }

    static final class InMemoryMerges implements CatalogMergePort {
        final Map<TrackId, CatalogMerge> tracks = new HashMap<>();
        final Map<LayoutId, CatalogMerge> layouts = new HashMap<>();

        @Override
        public void saveTrackMerge(TrackId source, CatalogMerge target) {
            tracks.put(source, target);
        }

        @Override
        public void saveLayoutMerge(LayoutId source, CatalogMerge target) {
            layouts.put(source, target);
        }

        @Override
        public Optional<CatalogMerge> trackTarget(TrackId trackId) {
            CatalogMerge found = null;
            TrackId current = trackId;
            while (tracks.containsKey(current)) {
                found = tracks.get(current);
                current = found.trackId();
            }
            return Optional.ofNullable(found);
        }

        @Override
        public Optional<CatalogMerge> layoutTarget(LayoutId layoutId) {
            CatalogMerge found = null;
            LayoutId current = layoutId;
            while (layouts.containsKey(current)) {
                found = layouts.get(current);
                current = found.layoutId();
            }
            return Optional.ofNullable(found);
        }
    }
}
