package com.ridei.sessions.domain.model;

import java.util.List;

/**
 * Resultat del processament d'una sessió que no són les voltes (C§1.8): model de cronometratge,
 * perfil, estat, mètriques, parades, anades al paddock, marca de fora del recinte, proposta de
 * porta i requadre de la traça.
 *
 * @param metrics     {@code null} mentre és {@code PENDING} i a les sessions sense traça (R67)
 * @param gateProposal {@code null} si no n'hi ha cap per a aquesta sessió
 * @param bounds      {@code null} sense traça
 * @param altitudeSource la que s'ha fet servir (o la demanada, mentre és {@code PENDING}); amb mètriques, la de {@link SessionMetrics}
 * @param trackContext {@code null} si la sessió no és d'una pista {@code TRAIL_NETWORK} (D11)
 */
public record SessionProcessing(
    TimingModel timingModel,
    ProcessingProfile profile,
    ProcessingState state,
    SessionMetrics metrics,
    List<Stop> stops,
    List<PaddockTrip> paddockTrips,
    boolean outsideVenue,
    GateProposal gateProposal,
    TraceBounds bounds,
    AltitudeSource altitudeSource,
    TrackContext trackContext
) {

    public SessionProcessing {
        if (timingModel == null || profile == null || state == null) {
            throw new IllegalArgumentException("Timing model, profile and processing state are required");
        }
        stops = stops == null ? List.of() : List.copyOf(stops);
        paddockTrips = paddockTrips == null ? List.of() : List.copyOf(paddockTrips);
        if (metrics != null) altitudeSource = metrics.altitudeSource();
        if (altitudeSource == null) altitudeSource = AltitudeSource.NONE;
    }

    public SessionProcessing(
        TimingModel timingModel, ProcessingProfile profile, ProcessingState state, SessionMetrics metrics, List<Stop> stops,
        List<PaddockTrip> paddockTrips, boolean outsideVenue, GateProposal gateProposal, TraceBounds bounds
    ) {
        this(timingModel, profile, state, metrics, stops, paddockTrips, outsideVenue, gateProposal, bounds, null, null);
    }

    /**
     * Sessió desada i encara no processada (C§1.7, {@code PENDING}): model i perfil ja decidits,
     * sense mètriques, parades, anades al paddock ni voltes, i {@code outsideVenue = false}.
     */
    public static SessionProcessing pending(TimingModel timingModel, ProcessingProfile profile, TraceBounds bounds, AltitudeSource altitudeSource) {
        return new SessionProcessing(timingModel, profile, ProcessingState.PENDING, null, List.of(), List.of(), false, null, bounds,
            altitudeSource, null);
    }

    /**
     * Sessió de circuit tancat cronometrada sobre el seu traçat, com abans de sesiones-enduro: les
     * sessions anteriors a la feature i les que l'app antiga puja amb traçat.
     */
    public static SessionProcessing closedCircuit(TraceBounds bounds) {
        return new SessionProcessing(TimingModel.LAYOUT, ProcessingProfile.CIRCUIT, ProcessingState.PROCESSED,
            null, List.of(), List.of(), false, null, bounds);
    }

    public SessionProcessing withState(ProcessingState newState) {
        return new SessionProcessing(timingModel, profile, newState, metrics, stops, paddockTrips, outsideVenue, gateProposal, bounds,
            altitudeSource, trackContext);
    }

    public SessionProcessing withTrackContext(TrackContext newContext) {
        return new SessionProcessing(timingModel, profile, state, metrics, stops, paddockTrips, outsideVenue, gateProposal, bounds,
            altitudeSource, newContext);
    }
}
