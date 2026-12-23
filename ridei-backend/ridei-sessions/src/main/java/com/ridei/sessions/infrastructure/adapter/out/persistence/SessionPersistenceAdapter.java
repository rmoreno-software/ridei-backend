package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.AssociatedLayout;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.LapSource;
import com.ridei.sessions.domain.model.PaddockTrip;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.SessionProcessing;
import com.ridei.sessions.domain.model.Stop;
import com.ridei.sessions.domain.model.StopKind;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.IdealLap;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.RecordingTimeZone;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.domain.model.TrackCondition;
import com.ridei.sessions.domain.model.TrackGeometry;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;

@Component
class SessionPersistenceAdapter implements SessionRepositoryPort {

    private static final TypeReference<List<double[]>> POINTS = new TypeReference<>() {};
    private static final TypeReference<List<VenueJson>> VENUES = new TypeReference<>() {};
    private static final TypeReference<List<StopJson>> STOPS = new TypeReference<>() {};
    private static final TypeReference<List<PaddockTripJson>> TRIPS = new TypeReference<>() {};
    private static final TypeReference<List<PauseJson>> PAUSES = new TypeReference<>() {};

    /** Formes JSON de les columnes JSONB. */
    record VenueJson(UUID id, String name) {}
    record StopJson(Instant startedAt, long durationMillis, String kind, Boolean inPaddock) {}
    record PaddockTripJson(Instant startedAt, long durationMillis) {}
    record PauseJson(Instant from, Instant to) {}
    record GateProposalJson(double[] left, double[] right, int crossingCount, int lapCount) {}

    private final SessionJpaRepository repository;
    private final ObjectMapper objectMapper;

    SessionPersistenceAdapter(SessionJpaRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    public void save(Session session) {
        SessionJpaEntity entity = repository.findById(session.id().value()).orElseGet(SessionJpaEntity::new);
        copy(session, entity);
        repository.save(entity);
    }

    @Override
    public List<SessionId> findIdsWithLapsLackingSpeed() {
        return repository.findIdsWithLapsLackingSpeed().stream().map(SessionId::new).toList();
    }

    @Override
    public Optional<Double> shortestValidNetworkLapMeters(TrackId trackId) {
        return Optional.ofNullable(repository.findShortestValidNetworkLap(trackId.value()));
    }

    @Override
    public List<Session> findByPreviousSession(SessionId previous) {
        return repository.findByPreviousSessionId(previous.value()).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Session> findByTrack(TrackId trackId) {
        return repository.findByTrackIdOrderByStartedAtAsc(trackId.value()).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Session> findByVenue(com.ridei.sessions.domain.model.VenueId venueId) {
        return repository.findByVenueIdOrderByStartedAtAsc(venueId.value()).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Session> findWithoutVenueIntersecting(com.ridei.sessions.domain.model.TraceBounds area) {
        return repository.findWithoutVenueIntersecting(area.minLatitude(), area.minLongitude(), area.maxLatitude(), area.maxLongitude())
            .stream().map(this::toDomain).toList();
    }

    @Override
    public List<SessionId> findLackingTrackRef() {
        return repository.findIdsLackingTrackRef().stream().map(SessionId::new).toList();
    }

    @Override
    public Optional<Session> findById(SessionId id) {
        return repository.findById(id.value()).map(this::toDomain);
    }

    @Override
    public List<Session> findByRider(RiderId riderId) {
        return repository.findByRiderIdOrderByStartedAtDesc(riderId.value()).stream().map(this::toDomain).toList();
    }

    @Override
    public void delete(SessionId id) {
        repository.deleteById(id.value());
    }

    // ── Dominio → JPA ───────────────────────────────────────────────────────────────────

    private void copy(Session s, SessionJpaEntity e) {
        LayoutSnapshot layout = s.layout();
        SessionAssociation association = s.association();
        SessionProcessing processing = s.processing();
        MotorbikeSnapshot motorbike = s.motorbike();
        e.id = s.id().value();
        e.riderId = s.riderId().value();
        e.name = s.name();

        e.venueId = association.venue() != null ? association.venue().id().value() : null;
        e.venueName = association.venue() != null ? association.venue().name() : null;
        e.trackId = association.track() != null ? association.track().id().value() : null;
        e.trackName = association.track() != null ? association.track().name() : layout != null ? layout.trackName() : null;
        e.trackDiscipline = association.track() != null ? association.track().discipline() : null;
        e.trackType = association.track() != null ? association.track().type().name() : null;
        e.layoutId = association.layout() != null ? association.layout().id().value() : null;
        e.layoutName = association.layout() != null ? association.layout().name() : null;
        e.layoutTimeable = association.layout() != null ? association.layout().timeable() : null;
        e.associationStatus = association.status().name();
        e.fixedLevel = association.fixedLevel().name();
        e.venueCandidates = association.candidates().isEmpty() ? null
            : write(association.candidates().stream().map(v -> new VenueJson(v.id().value(), v.name())).toList());
        e.suggestedPin = association.suggestedPin() != null
            ? write(new double[] {association.suggestedPin().latitude(), association.suggestedPin().longitude()}) : null;

        e.layoutPath = layout != null ? writePoints(layout.geometry().path()) : null;
        e.finishLine = layout != null
            ? writePoints(List.of(layout.geometry().finishLine().left(), layout.geometry().finishLine().right())) : null;
        e.sectorCount = layout != null ? layout.geometry().sectorCount() : null;

        e.motorbikeId = motorbike.motorbikeId().value();
        e.motorbikeName = motorbike.displayName();
        e.motorbikeCategory = motorbike.category();
        e.motorbikeCategoryGroup = motorbike.categoryGroup();
        e.startedAt = s.startedAt();
        e.endedAt = s.endedAt();
        e.temperatureCelsius = s.conditions().temperatureCelsius();
        e.trackCondition = s.conditions().trackCondition() != null ? s.conditions().trackCondition().name() : null;
        e.notes = s.notes();
        e.timeZone = s.timeZone().map(RecordingTimeZone::id).orElse(null);

        e.timingModel = processing.timingModel().name();
        e.processingProfile = processing.profile().name();
        e.processingState = processing.state().name();
        e.outsideVenue = processing.outsideVenue();
        SessionMetrics metrics = processing.metrics();
        e.durationMs = metrics != null ? metrics.durationMillis() : null;
        e.movingMs = metrics != null ? metrics.movingMillis() : null;
        e.distanceM = metrics != null ? metrics.distanceMeters() : null;
        e.elevationGainM = metrics != null ? metrics.elevationGainMeters() : null;
        e.altitudeSource = processing.altitudeSource().name();
        e.stopCount = metrics != null ? metrics.stopCount() : null;
        e.stops = processing.stops().isEmpty() ? null : write(processing.stops().stream()
            .map(st -> new StopJson(st.startedAt(), st.durationMillis(), st.kind().name(), st.inPaddock())).toList());
        e.paddockTrips = processing.paddockTrips().isEmpty() ? null : write(processing.paddockTrips().stream()
            .map(t -> new PaddockTripJson(t.startedAt(), t.durationMillis())).toList());
        GateProposal proposal = processing.gateProposal();
        e.gateProposal = proposal == null ? null : write(new GateProposalJson(
            new double[] {proposal.left().latitude(), proposal.left().longitude()},
            new double[] {proposal.right().latitude(), proposal.right().longitude()},
            proposal.crossingCount(), proposal.lapCount()));
        e.trackContext = processing.trackContext() == null ? null : write(processing.trackContext());
        TraceBounds bounds = processing.bounds();
        e.bboxMinLat = bounds != null ? bounds.minLatitude() : null;
        e.bboxMinLon = bounds != null ? bounds.minLongitude() : null;
        e.bboxMaxLat = bounds != null ? bounds.maxLatitude() : null;
        e.bboxMaxLon = bounds != null ? bounds.maxLongitude() : null;
        e.pauses = s.pauses().isEmpty() ? null
            : write(s.pauses().stream().map(p -> new PauseJson(p.from(), p.to())).toList());
        e.previousSessionId = s.continuation().previousSessionId() != null ? s.continuation().previousSessionId().value() : null;
        e.nextSessionId = s.continuation().nextSessionId() != null ? s.continuation().nextSessionId().value() : null;

        e.reversedDirection = layout != null ? s.timing().reversedDirection() : null;
        e.bestLapMs = s.bestLap().map(Lap::durationMillis).orElse(null);
        e.idealLapMs = s.idealLap().map(IdealLap::totalMillis).orElse(null);
        e.validLapCount = s.timing().validLaps().size();
        e.laps.clear();
        s.timing().laps().forEach(lap -> e.laps.add(toEmbeddable(lap)));
        e.createdAt = s.createdAt();
        e.updatedAt = s.updatedAt();
    }

    private static LapEmbeddable toEmbeddable(Lap lap) {
        LapEmbeddable e = new LapEmbeddable();
        e.lapNumber = lap.number();
        e.startedAt = lap.startedAt();
        e.durationMs = lap.durationMillis();
        e.sectorMs = lap.sectorMillis().toArray(Long[]::new);
        e.distanceM = Math.round(lap.distanceMeters() * 10) / 10.0;
        e.validity = lap.validity().name();
        e.minSpeedKmh = lap.speedRange().map(SpeedRange::minKmh).orElse(null);
        e.maxSpeedKmh = lap.speedRange().map(SpeedRange::maxKmh).orElse(null);
        e.hasStop = lap.hasStop();
        e.netTimeMs = lap.netTimeMillis();
        e.direction = lap.direction() != null ? lap.direction().name() : null;
        e.outsidePerimeter = lap.outsidePerimeter();
        e.gateStatus = lap.gateStatus() != null ? lap.gateStatus().name() : null;
        e.source = lap.source().name();
        return e;
    }

    // ── JPA → dominio ───────────────────────────────────────────────────────────────────

    private Session toDomain(SessionJpaEntity e) {
        VenueRef venue = e.venueId != null ? new VenueRef(VenueId.of(e.venueId), e.venueName) : null;
        TrackRef track = e.trackId != null
            ? new TrackRef(TrackId.of(e.trackId), e.trackName, e.trackDiscipline, e.trackType != null ? TrackType.valueOf(e.trackType) : null)
            : null;
        AssociatedLayout associatedLayout = e.layoutId != null
            ? new AssociatedLayout(LayoutId.of(e.layoutId), e.layoutName, !Boolean.FALSE.equals(e.layoutTimeable))
            : null;
        List<VenueRef> candidates = e.venueCandidates == null ? List.of()
            : read(e.venueCandidates, VENUES).stream().map(v -> new VenueRef(VenueId.of(v.id()), v.name())).toList();
        GeoPoint pin = e.suggestedPin == null ? null : toPoint(read(e.suggestedPin, double[].class));
        SessionAssociation association = new SessionAssociation(
            AssociationStatus.valueOf(e.associationStatus), FixedLevel.valueOf(e.fixedLevel), venue, track, associatedLayout, candidates, pin);

        LayoutSnapshot layout = null;
        if (e.layoutPath != null && e.finishLine != null && e.sectorCount != null) {
            List<GeoPoint> finish = readPoints(e.finishLine);
            TrackGeometry geometry = TrackGeometry.of(Gate.of(finish.get(0), finish.get(1)), readPoints(e.layoutPath), e.sectorCount);
            layout = new LayoutSnapshot(VenueId.of(e.venueId), e.venueName, e.trackName, LayoutId.of(e.layoutId), e.layoutName, geometry);
        }
        MotorbikeSnapshot motorbike = new MotorbikeSnapshot(
            MotorbikeId.of(e.motorbikeId), e.motorbikeName, e.motorbikeCategory, e.motorbikeCategoryGroup);
        Conditions conditions = new Conditions(
            e.temperatureCelsius, e.trackCondition != null ? TrackCondition.valueOf(e.trackCondition) : null);
        List<Lap> laps = e.laps.stream().map(SessionPersistenceAdapter::toLap).toList();

        SessionMetrics metrics = e.durationMs == null ? null : new SessionMetrics(
            e.durationMs, e.movingMs, e.distanceM, e.elevationGainM, AltitudeSource.valueOf(e.altitudeSource), e.stopCount);
        List<Stop> stops = e.stops == null ? List.of() : read(e.stops, STOPS).stream()
            .map(st -> new Stop(st.startedAt(), st.durationMillis(), StopKind.valueOf(st.kind()), st.inPaddock())).toList();
        List<PaddockTrip> trips = e.paddockTrips == null ? List.of() : read(e.paddockTrips, TRIPS).stream()
            .map(t -> new PaddockTrip(t.startedAt(), t.durationMillis())).toList();
        GateProposal proposal = null;
        if (e.gateProposal != null) {
            GateProposalJson json = read(e.gateProposal, GateProposalJson.class);
            proposal = new GateProposal(toPoint(json.left()), toPoint(json.right()), json.crossingCount(), json.lapCount());
        }
        TraceBounds bounds = e.bboxMinLat == null ? null : new TraceBounds(e.bboxMinLat, e.bboxMinLon, e.bboxMaxLat, e.bboxMaxLon);
        SessionProcessing processing = new SessionProcessing(
            TimingModel.valueOf(e.timingModel), ProcessingProfile.valueOf(e.processingProfile), ProcessingState.valueOf(e.processingState),
            metrics, stops, trips, e.outsideVenue, proposal, bounds, AltitudeSource.valueOf(e.altitudeSource),
            e.trackContext == null ? null : read(e.trackContext, TrackContext.class));
        List<Pause> pauses = e.pauses == null ? List.of()
            : read(e.pauses, PAUSES).stream().map(p -> new Pause(p.from(), p.to())).toList();
        Continuation continuation = new Continuation(
            e.previousSessionId != null ? SessionId.of(e.previousSessionId) : null,
            e.nextSessionId != null ? SessionId.of(e.nextSessionId) : null);

        LapTiming timing = new LapTiming(laps, e.sectorCount != null ? e.sectorCount : 0, Boolean.TRUE.equals(e.reversedDirection));
        return Session.reconstitute(
            SessionId.of(e.id), RiderId.of(e.riderId), association, layout, motorbike, e.name, conditions, e.notes,
            e.timeZone != null ? new RecordingTimeZone(e.timeZone) : null,
            e.startedAt, e.endedAt, timing, processing, continuation, pauses, e.createdAt, e.updatedAt);
    }

    private static Lap toLap(LapEmbeddable l) {
        return new Lap(l.lapNumber, l.startedAt, l.durationMs, Arrays.asList(l.sectorMs), l.distanceM, LapValidity.valueOf(l.validity),
            l.minSpeedKmh != null && l.maxSpeedKmh != null ? new SpeedRange(l.minSpeedKmh, l.maxSpeedKmh) : null, l.hasStop,
            l.netTimeMs, l.direction != null ? LapDirection.valueOf(l.direction) : null, l.outsidePerimeter,
            l.gateStatus != null ? GateStatus.valueOf(l.gateStatus) : null, l.source != null ? LapSource.valueOf(l.source) : null);
    }

    private static GeoPoint toPoint(double[] latLon) {
        return GeoPoint.of(latLon[0], latLon[1]);
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize session column", ex);
        }
    }

    private <T> T read(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Corrupt session column", ex);
        }
    }

    private <T> T read(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Corrupt session column", ex);
        }
    }

    private String writePoints(List<GeoPoint> points) {
        try {
            return objectMapper.writeValueAsString(points.stream().map(p -> new double[] {p.latitude(), p.longitude()}).toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize layout geometry", e);
        }
    }

    private List<GeoPoint> readPoints(String json) {
        try {
            return objectMapper.readValue(json, POINTS).stream().map(p -> GeoPoint.of(p[0], p[1])).toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupt layout geometry", e);
        }
    }
}
