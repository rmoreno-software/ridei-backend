package com.ridei.sessions.application;

import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

/** C§1.10: {@code { venueId, trackId, layoutId }} o {@code { noVenue: true }}. */
public record ChangeAssociationCommand(
    RiderId riderId, SessionId sessionId, VenueId venueId, TrackId trackId, LayoutId layoutId, boolean noVenue
) {
    public ChangeAssociationCommand {
        if (riderId == null || sessionId == null) throw new IllegalArgumentException("Rider and session are required");
        if (noVenue && (venueId != null || trackId != null || layoutId != null)) {
            throw new IllegalArgumentException("noVenue cannot come with a venue, track or layout");
        }
        if (!noVenue && (venueId == null || trackId == null)) throw new IllegalArgumentException("venueId and trackId are required");
    }
}
