package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.ridei.sessions.domain.model.AssociatedLayout;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;

/**
 * Associació d'una sessió en pujar-la (C§1.7, passos 0–5; R11–R13, R62, R86, R89, R92).
 *
 * <p>Les fusions de pistes i de traçats ja les ha seguit qui crida (el recinte, el catàleg en
 * llegir-lo): aquí arriben els ids que es queden.
 */
public final class UploadAssociation {

    private static final String TRIAL = "TRIAL";
    private static final double EXTRA_RADIUS_KM = 2;

    private UploadAssociation() {}

    /** El que ha enviat l'app, amb {@code fixedLevel} ja resolt i validat. */
    public record Request(VenueId venueId, TrackId trackId, LayoutId layoutId, FixedLevel fixedLevel) {

        /**
         * {@code fixedLevel} absent: {@code LAYOUT} amb traçat (app antiga), si no {@code NONE}.
         *
         * @throws IllegalArgumentException si {@code fixedLevel} no és coherent amb els ids (400)
         */
        public static Request of(VenueId venueId, TrackId trackId, LayoutId layoutId, FixedLevel fixedLevel) {
            FixedLevel fixed = fixedLevel != null ? fixedLevel : layoutId != null ? FixedLevel.LAYOUT : FixedLevel.NONE;
            if (layoutId != null && fixed != FixedLevel.LAYOUT) {
                throw new IllegalArgumentException("With a layout, fixedLevel must be LAYOUT");
            }
            if (fixed.fixes(FixedLevel.VENUE) && venueId == null) throw new IllegalArgumentException("A fixed venue needs venueId");
            if (fixed == FixedLevel.TRACK && trackId == null) throw new IllegalArgumentException("A fixed track needs trackId");
            if (fixed == FixedLevel.LAYOUT && layoutId == null) throw new IllegalArgumentException("A fixed layout needs layoutId");
            return new Request(venueId, trackId, layoutId, fixed);
        }
    }

    /** @param notice l'avís que rep el pilot (C§1.12), si n'hi ha */
    public record Result(SessionAssociation association, Optional<NoticeType> notice) {}

    /** On es busquen els recintes propers (pla §0.8). */
    public record SearchArea(GeoPoint center, double radiusKm) {}

    /** Centre del requadre de la traça, i radi de mitja diagonal + 2 km, com a molt {@code nearbyMaxRadiusKm} ⚙. */
    public static SearchArea searchArea(TraceBounds bounds, ProcessingSettings settings) {
        GeoPoint center = GeoPoint.of((bounds.minLatitude() + bounds.maxLatitude()) / 2, (bounds.minLongitude() + bounds.maxLongitude()) / 2);
        PlanarProjection plane = PlanarProjection.around(center);
        double halfDiagonalKm = plane.toPlane(GeoPoint.of(bounds.maxLatitude(), bounds.maxLongitude())).length() / 1000;
        return new SearchArea(center, Math.min(settings.nearbyMaxRadiusKm(), halfDiagonalKm + EXTRA_RADIUS_KM));
    }

    /**
     * @param requestedVenue el recinte enviat tal com és ara (seguint fusions); {@code null} si no se'n
     *                       va enviar cap o ja no existeix
     * @param nearby         recintes propers a la traça (per a R13)
     */
    public static Result resolve(
        Request request, SiteVenue requestedVenue, List<SiteVenue> nearby, Telemetry telemetry, List<Pause> pauses,
        String motorbikeCategoryGroup, ProcessingSettings settings
    ) {
        // Pas 0: el que ja no quadra es descarta amb tots els nivells de sota.
        FixedLevel fixed = request.fixedLevel();
        SiteVenue venue = requestedVenue;
        if (venue == null) fixed = FixedLevel.NONE;
        SiteTrack track = null;
        if (venue != null && request.trackId() != null) {
            track = venue.track(request.trackId()).orElse(null);
            if (track == null) fixed = FixedLevel.lowest(fixed, FixedLevel.VENUE);
        } else if (venue != null && request.layoutId() != null) {
            track = venue.trackOfLayout(request.layoutId()).orElse(null);
            if (track == null) fixed = FixedLevel.lowest(fixed, FixedLevel.VENUE);
        }
        SiteLayout layout = null;
        if (track != null && request.layoutId() != null) {
            layout = needsLayout(track) ? track.layout(request.layoutId()).orElse(null) : null;
            if (layout == null) fixed = FixedLevel.lowest(fixed, FixedLevel.TRACK);
        }
        if (track == null && fixed == FixedLevel.LAYOUT) fixed = FixedLevel.VENUE;

        // Pas 1: el recinte no fixat es comprova amb la traça sencera (R13).
        if (!fixed.fixes(FixedLevel.VENUE)) {
            SessionMetricsCalculator.Result metrics = SessionMetricsCalculator.calculate(telemetry,
                ProcessingPolicy.decide(null, false, motorbikeCategoryGroup).profile(), pauses, settings);
            VenueAssociator.Outcome outcome = VenueAssociator.associate(
                metrics.usableSamples(), metrics.stopIntervals(), withRequested(nearby, requestedVenue), settings);
            switch (outcome.status()) {
                case NO_VENUE -> {
                    return new Result(new SessionAssociation(AssociationStatus.NO_VENUE, FixedLevel.NONE, null, null, null,
                        List.of(), outcome.suggestedPin()), Optional.empty());
                }
                case VENUE_TIE -> {
                    return new Result(new SessionAssociation(AssociationStatus.VENUE_TIE, FixedLevel.NONE, null, null, null,
                        outcome.tied().stream().map(SiteVenue::ref).toList(), null), Optional.of(NoticeType.VENUE_CHOICE_NEEDED));
                }
                default -> {
                    if (venue == null || !venue.id().equals(outcome.venue().id())) {
                        // Pas 2: el recinte ha canviat; la pista i el traçat enviats es descarten.
                        venue = outcome.venue();
                        track = outcome.track();
                        layout = null;
                    } else if (track == null) {
                        track = outcome.track();
                    }
                }
            }
        } else if (track == null) {
            // Pas 2 amb el recinte fixat: R62.
            SessionMetricsCalculator.Result metrics = SessionMetricsCalculator.calculate(telemetry,
                ProcessingPolicy.decide(null, false, motorbikeCategoryGroup).profile(), pauses, settings);
            track = VenueAssociator.chooseTrack(metrics.usableSamples(), metrics.stopIntervals(), venue, settings);
        }

        if (track == null) {
            return new Result(new SessionAssociation(AssociationStatus.PENDING_TRACK, FixedLevel.lowest(fixed, FixedLevel.VENUE),
                venue.ref(), null, null, List.of(), null), Optional.of(NoticeType.TRACK_CHOICE_NEEDED));
        }
        FixedLevel trackFixed = FixedLevel.lowest(fixed, FixedLevel.TRACK);
        if (!needsLayout(track)) {
            // Xarxa o trial: el traçat s'ignora (R3, R55).
            return new Result(new SessionAssociation(AssociationStatus.ASSOCIATED, trackFixed, venue.ref(), track.ref(), null,
                List.of(), null), Optional.empty());
        }
        // Pas 3: el traçat d'un circuit tancat el tria sempre el pilot (R86).
        if (layout != null) {
            return new Result(new SessionAssociation(AssociationStatus.ASSOCIATED, fixed, venue.ref(), track.ref(),
                new AssociatedLayout(layout.id(), layout.name(), layout.timeable()), List.of(), null), Optional.empty());
        }
        if (track.layouts().isEmpty()) {
            return new Result(new SessionAssociation(AssociationStatus.PENDING_LAYOUT, trackFixed, venue.ref(), track.ref(), null,
                List.of(), null), Optional.empty());
        }
        return new Result(new SessionAssociation(AssociationStatus.PENDING_LAYOUT_CHOICE, trackFixed, venue.ref(), track.ref(), null,
            List.of(), null), Optional.of(NoticeType.LAYOUT_CHOICE_NEEDED));
    }

    /** Circuit tancat que no és de trial: necessita un traçat per cronometrar (R86, R55). */
    public static boolean needsLayout(SiteTrack track) {
        return track.ref().type() == TrackType.CLOSED_CIRCUIT && !TRIAL.equals(track.ref().discipline());
    }

    private static List<SiteVenue> withRequested(List<SiteVenue> nearby, SiteVenue requested) {
        if (requested == null || nearby.stream().anyMatch(v -> v.id().equals(requested.id()))) return nearby;
        List<SiteVenue> all = new ArrayList<>(nearby);
        all.add(requested);
        return all;
    }
}
