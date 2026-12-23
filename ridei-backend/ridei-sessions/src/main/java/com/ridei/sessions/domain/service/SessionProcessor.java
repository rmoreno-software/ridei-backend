package com.ridei.sessions.domain.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.PaddockTrip;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SessionProcessing;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.Stop;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.service.GateCrossingDetector.Crossing;

/**
 * Processa una sessió amb una associació ja decidida (pla §1.4): perfil i model (R54) → mostres
 * (R19) → parades i mètriques (R20–R25) → voltes segons el model ({@code LAYOUT}: {@link LapTimer};
 * {@code NETWORK}: {@link NetworkLapTimer} i, sense porta, {@link GateProposer}; {@code NONE}: cap)
 * → {@code outsideVenue} (R15) → creuaments de la porta actual (R88).
 *
 * <p>No llança mai excepcions per les dades (pla §0.10): qualsevol telemetria que la pujada ha
 * acceptat dona un resultat.
 */
public final class SessionProcessor {

    private SessionProcessor() {}

    /**
     * @param altitudeSource         la que ha demanat l'app; {@code null}: la que porten les mostres (C§1.7)
     * @param motorbikeCategoryGroup per al perfil sense pista (R62)
     * @param venue                  el recinte associat tal com és ara al catàleg; {@code null} sense recinte
     * @param excludedGateCenters    centres de les propostes que el pilot ha descartat a la pista (R57)
     * @param shortestKnownLapMeters volta vàlida més curta de la pista; {@code null} si no n'hi ha cap
     */
    public record Input(
        Telemetry telemetry, List<Pause> pauses, AltitudeSource altitudeSource, SessionAssociation association,
        String motorbikeCategoryGroup, SiteVenue venue, List<GeoPoint> excludedGateCenters, Double shortestKnownLapMeters,
        ProcessingSettings settings
    ) {
        public Input {
            pauses = pauses == null ? List.of() : List.copyOf(pauses);
            excludedGateCenters = excludedGateCenters == null ? List.of() : List.copyOf(excludedGateCenters);
        }
    }

    /**
     * @param layout        {@code null} sense model {@code LAYOUT} o amb un traçat no cronometrable (R86)
     * @param gateId        porta activa de la pista de xarxa amb què s'ha cronometrat; {@code null} si no n'hi ha
     * @param gateCrossings creuaments d'aquesta porta (R88). Reemplacen els anteriors de la sessió.
     */
    public record Result(LapTiming timing, LayoutSnapshot layout, SessionProcessing processing, UUID gateId, List<Crossing> gateCrossings) {

        public List<GateCrossingRecord> crossingRecords(SessionId sessionId, RiderId riderId, TrackId trackId) {
            if (gateId == null) return List.of();
            return gateCrossings.stream()
                .map(c -> new GateCrossingRecord(sessionId, riderId, trackId, gateId, Instant.ofEpochMilli(c.timeMillis()), c.direction()))
                .toList();
        }
    }

    public static Result process(Input input) {
        SessionAssociation association = input.association();
        ProcessingSettings settings = input.settings();
        SiteTrack track = siteTrack(input.venue(), association);
        // Sessions anteriors a la feature: fins a D10 no tenen pista, però el traçat la diu.
        TrackRef trackRef = association.track() != null ? association.track() : track != null ? track.ref() : null;
        ProcessingPolicy.Decision decision = ProcessingPolicy.decide(
            trackRef, association.layout() != null, input.motorbikeCategoryGroup());
        AltitudeSource altitude = input.altitudeSource() != null ? input.altitudeSource() : input.telemetry().detectedAltitudeSource();

        SessionMetricsCalculator.Result metrics = SessionMetricsCalculator.calculate(
            input.telemetry(), decision.profile(), input.pauses(), altitude, settings);
        List<TelemetrySample> usable = metrics.usableSamples();
        boolean network = track != null && track.isTrailNetwork() && decision.timingModel() == TimingModel.NETWORK;

        LapTiming timing = LapTiming.NONE;
        LayoutSnapshot layout = null;
        List<PaddockTrip> paddockTrips = List.of();
        GateProposal proposal = null;
        UUID gateId = null;
        List<Crossing> crossings = List.of();
        TrackContext context = null;

        if (decision.timingModel() == TimingModel.LAYOUT) {
            layout = layoutSnapshot(input.venue(), track, association);
            if (layout != null) {
                timing = LapTimer.time(input.telemetry(), layout.geometry(), decision.profile(), metrics.stopIntervals()).timing();
            }
        } else if (network) {
            context = new TrackContext(track.gate() != null, track.gateProposalsDisabled());
            if (track.gate() != null) {
                NetworkLapTimer.Result laps = NetworkLapTimer.time(usable,
                    new NetworkLapTimer.Context(track.gate().line(), track.gate().status(), input.venue().paddock(),
                        input.venue().perimeter(), input.shortestKnownLapMeters()),
                    metrics.stopIntervals(), decision.profile(), settings);
                timing = new LapTiming(laps.laps(), 0, false);
                paddockTrips = laps.paddockTrips();
                gateId = track.gate().id();
                crossings = laps.crossings();
            } else if (!track.gateProposalsDisabled()) {
                proposal = GateProposer.propose(usable, metrics.stopIntervals(), input.venue().paddock(), input.excludedGateCenters(),
                    input.shortestKnownLapMeters(), decision.profile(), settings).orElse(null);
            }
        }

        List<Stop> stops = network ? inPaddock(metrics, input.venue()) : metrics.stops();
        boolean outsideVenue = input.venue() != null && input.venue().perimeter() != null && usable.size() >= 2
            && VenueAssociator.outsideVenue(usable, metrics.stopIntervals(), input.venue(), settings);

        SessionProcessing processing = new SessionProcessing(decision.timingModel(), decision.profile(), ProcessingState.PROCESSED,
            metrics.metrics(), stops, paddockTrips, outsideVenue, proposal, TraceBounds.of(input.telemetry()), altitude, context);
        return new Result(timing, layout, processing, gateId, crossings);
    }

    private static SiteTrack siteTrack(SiteVenue venue, SessionAssociation association) {
        if (venue == null) return null;
        if (association.track() != null) return venue.track(association.track().id()).orElse(null);
        if (association.layout() != null) return venue.trackOfLayout(association.layout().id()).orElse(null);
        return null;
    }

    /** Traçat cronometrable tal com és ara al catàleg; {@code null} si no ho és o ja no hi és. */
    private static LayoutSnapshot layoutSnapshot(SiteVenue venue, SiteTrack track, SessionAssociation association) {
        if (track == null || association.layout() == null) return null;
        SiteLayout layout = track.layout(association.layout().id()).orElse(null);
        if (layout == null || !layout.timeable()) return null;
        return new LayoutSnapshot(venue.id(), venue.ref().name(), track.ref().name(), layout.id(), layout.name(), layout.geometry());
    }

    /** R23: a les pistes de xarxa, cada parada diu si és al paddock (sense paddock, {@code false}). */
    private static List<Stop> inPaddock(SessionMetricsCalculator.Result metrics, SiteVenue venue) {
        List<StopInterval> intervals = metrics.stopIntervals();
        List<Stop> stops = metrics.stops();
        return java.util.stream.IntStream.range(0, stops.size())
            .mapToObj(i -> {
                Stop stop = stops.get(i);
                GeoPoint centroid = intervals.get(i).centroid();
                boolean inside = venue.paddock() != null && centroid != null && venue.paddock().contains(centroid);
                return new Stop(stop.startedAt(), stop.durationMillis(), stop.kind(), inside);
            })
            .toList();
    }
}
