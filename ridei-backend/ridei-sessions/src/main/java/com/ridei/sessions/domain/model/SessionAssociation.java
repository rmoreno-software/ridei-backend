package com.ridei.sessions.domain.model;

import java.util.List;

/**
 * Associació de la sessió amb el catàleg (R11–R15, R62, R86, R89, C§1.8): recinte, pista i
 * traçat (cadascun nul·lable), l'estat i fins on l'ha fixat el pilot.
 *
 * @param candidates   només amb {@code VENUE_TIE}
 * @param suggestedPin només amb {@code NO_VENUE} (END-19)
 */
public record SessionAssociation(
    AssociationStatus status,
    FixedLevel fixedLevel,
    VenueRef venue,
    TrackRef track,
    AssociatedLayout layout,
    List<VenueRef> candidates,
    GeoPoint suggestedPin
) {

    public SessionAssociation {
        if (status == null || fixedLevel == null) throw new IllegalArgumentException("Association status and fixed level are required");
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        if (track != null && venue == null) throw new IllegalArgumentException("A track needs its venue");
        // Un traçat sense pista només el tenen les sessions anteriors a la feature fins que D10 en
        // resol la pista (BackfillTrackRefs).
        if (layout != null && venue == null) throw new IllegalArgumentException("A layout needs its venue");
        if (fixedLevel.fixes(FixedLevel.VENUE) && venue == null && status != AssociationStatus.NO_VENUE) {
            throw new IllegalArgumentException("A fixed venue is required");
        }
        if (fixedLevel.fixes(FixedLevel.TRACK) && track == null && layout == null) throw new IllegalArgumentException("A fixed track is required");
        if (fixedLevel.fixes(FixedLevel.LAYOUT) && layout == null) throw new IllegalArgumentException("A fixed layout is required");
        if (status == AssociationStatus.ASSOCIATED && track == null && layout == null) throw new IllegalArgumentException("An associated session needs a track");
        if (status == AssociationStatus.VENUE_TIE && candidates.size() < 2) throw new IllegalArgumentException("A venue tie needs candidates");
        if (status != AssociationStatus.VENUE_TIE && !candidates.isEmpty()) throw new IllegalArgumentException("Only a venue tie has candidates");
        if (status != AssociationStatus.NO_VENUE && suggestedPin != null) throw new IllegalArgumentException("Only a session without venue has a suggested pin");
    }

    /** Sessió associada a un traçat triat pel pilot (app anterior a la feature, sessions migrades). */
    public static SessionAssociation fixedLayout(VenueRef venue, TrackRef track, AssociatedLayout layout) {
        return new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.LAYOUT, venue, track, layout, List.of(), null);
    }

    /** "No és de cap recinte" triat pel pilot (R87, R89): queda fixat sense recinte. */
    public static SessionAssociation fixedNoVenue() {
        return new SessionAssociation(AssociationStatus.NO_VENUE, FixedLevel.VENUE, null, null, null, List.of(), null);
    }

    /** El pilot ha fixat aquest nivell, directament o en fixar-ne un de sota (R89). */
    public boolean isFixed(FixedLevel level) {
        return fixedLevel.fixes(level);
    }

    public boolean hasTrack() {
        return track != null;
    }
}
