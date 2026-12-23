package com.ridei.sessions.domain.model;

/**
 * Mètriques de la sessió (R20–R25, C§1.8).
 *
 * @param elevationGainMeters {@code null} si la sessió no té altitud ({@code altitudeSource NONE})
 */
public record SessionMetrics(
    long durationMillis,
    long movingMillis,
    long distanceMeters,
    Long elevationGainMeters,
    AltitudeSource altitudeSource,
    int stopCount
) {

    public SessionMetrics {
        if (durationMillis < 0 || movingMillis < 0 || movingMillis > durationMillis) {
            throw new IllegalArgumentException("Moving time must be between zero and the duration");
        }
        if (distanceMeters < 0 || stopCount < 0) throw new IllegalArgumentException("Distance and stop count cannot be negative");
        if (altitudeSource == null) altitudeSource = AltitudeSource.NONE;
        if (altitudeSource == AltitudeSource.NONE) elevationGainMeters = null;
    }
}
