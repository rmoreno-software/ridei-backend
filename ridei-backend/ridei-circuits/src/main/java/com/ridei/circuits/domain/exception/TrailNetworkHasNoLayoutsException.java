package com.ridei.circuits.domain.exception;

import com.ridei.circuits.domain.model.TrackId;

/** Una pista TRAIL_NETWORK no té traçats (R3): 422 {@code TRAIL_NETWORK_HAS_NO_LAYOUTS}. */
public class TrailNetworkHasNoLayoutsException extends RuntimeException {
    public TrailNetworkHasNoLayoutsException(TrackId trackId) {
        super("Track " + trackId.value() + " is a trail network and has no layouts");
    }
}
