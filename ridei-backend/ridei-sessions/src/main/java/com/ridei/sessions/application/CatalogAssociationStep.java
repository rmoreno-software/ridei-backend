package com.ridei.sessions.application;

import java.util.List;
import java.util.Optional;

import com.ridei.sessions.domain.model.CatalogMerge;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.CatalogMergePort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.service.UploadAssociation;

/**
 * Pas 0 de la pujada (C§1.7): seguir les fusions de traçats i pistes (les de recintes les segueix
 * circuits), llegir el recinte i associar per la traça el que no estigui fixat o ja no existeixi.
 * El fan servir la pujada i el recàlcul (C§1.8, decisió 2026-12-22).
 */
final class CatalogAssociationStep {

    /** @param venue el recinte de l'associació resultant, ja llegit; {@code null} si no en té */
    record Outcome(UploadAssociation.Result result, SiteVenue venue) {}

    private final SiteCatalogPort catalog;
    private final CatalogMergePort merges;
    private final ProcessingSettings settings;

    CatalogAssociationStep(SiteCatalogPort catalog, CatalogMergePort merges, ProcessingSettings settings) {
        this.catalog = catalog;
        this.merges = merges;
        this.settings = settings;
    }

    Outcome resolve(UploadAssociation.Request request, Telemetry telemetry, List<Pause> pauses, String categoryGroup) {
        request = followMerges(request);
        SiteVenue requested = request.venueId() == null ? null : catalog.findSite(request.venueId()).orElse(null);
        List<SiteVenue> nearby = List.of();
        if (requested == null || !request.fixedLevel().fixes(FixedLevel.VENUE)) {
            UploadAssociation.SearchArea area = UploadAssociation.searchArea(TraceBounds.of(telemetry), settings);
            nearby = catalog.findNearby(area.center(), area.radiusKm());
        }
        UploadAssociation.Result association = UploadAssociation.resolve(
            request, requested, nearby, telemetry, pauses, categoryGroup, settings);
        return new Outcome(association, venueOf(association, requested, nearby));
    }

    /** La petició amb les fusions seguides; buit si cap element no s'ha fusionat. */
    Optional<UploadAssociation.Request> merged(UploadAssociation.Request request) {
        UploadAssociation.Request followed = followMerges(request);
        return followed.equals(request) ? Optional.empty() : Optional.of(followed);
    }

    private UploadAssociation.Request followMerges(UploadAssociation.Request request) {
        VenueId venue = request.venueId();
        TrackId track = request.trackId();
        LayoutId layout = request.layoutId();
        Optional<CatalogMerge> layoutTarget = layout == null ? Optional.empty() : merges.layoutTarget(layout);
        if (layoutTarget.isPresent()) {
            venue = layoutTarget.get().venueId();
            track = track == null ? null : layoutTarget.get().trackId();
            layout = layoutTarget.get().layoutId();
        } else if (track != null) {
            Optional<CatalogMerge> trackTarget = merges.trackTarget(track);
            if (trackTarget.isPresent()) {
                venue = trackTarget.get().venueId();
                track = trackTarget.get().trackId();
            }
        }
        return new UploadAssociation.Request(venue, track, layout, request.fixedLevel());
    }

    private static SiteVenue venueOf(UploadAssociation.Result association, SiteVenue requested, List<SiteVenue> nearby) {
        if (association.association().venue() == null) return null;
        VenueId id = association.association().venue().id();
        if (requested != null && requested.id().equals(id)) return requested;
        return nearby.stream().filter(v -> v.id().equals(id)).findFirst().orElse(null);
    }
}
