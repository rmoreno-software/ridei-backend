package com.ridei.circuits.domain.exception;

/** 422 NOT_A_TRAIL_NETWORK: acció de porta en un circuit tancat. */
public class NotATrailNetworkException extends RuntimeException {
    public NotATrailNetworkException() {
        super("The track is not a trail network");
    }
}
