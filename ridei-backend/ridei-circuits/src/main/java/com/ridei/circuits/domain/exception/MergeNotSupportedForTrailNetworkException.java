package com.ridei.circuits.domain.exception;

/** 422 MERGE_NOT_SUPPORTED_FOR_TRAIL_NETWORK (END-101, R83). */
public class MergeNotSupportedForTrailNetworkException extends RuntimeException {
    public MergeNotSupportedForTrailNetworkException(String message) {
        super(message);
    }
}
