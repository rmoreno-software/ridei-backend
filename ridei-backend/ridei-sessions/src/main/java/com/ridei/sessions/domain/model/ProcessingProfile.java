package com.ridei.sessions.domain.model;

/**
 * Perfil de processament (R54, pla §0.1), amb els seus llindars: precisió màxima (R19, {@code >}
 * estricte), forat de volta i velocitat màxima plausible.
 */
public enum ProcessingProfile {
    OFF_ROAD(20, 30_000, 90),
    /** Sense límit propi: el perfil circuit treu els pics amb {@code SpeedProfile}, com abans. */
    CIRCUIT(25, 5_000, Double.POSITIVE_INFINITY);

    private final double maxAccuracyMeters;
    private final long lapGapMillis;
    private final double maxPlausibleSpeedKmh;

    ProcessingProfile(double maxAccuracyMeters, long lapGapMillis, double maxPlausibleSpeedKmh) {
        this.maxAccuracyMeters = maxAccuracyMeters;
        this.lapGapMillis = lapGapMillis;
        this.maxPlausibleSpeedKmh = maxPlausibleSpeedKmh;
    }

    public double maxAccuracyMeters() { return maxAccuracyMeters; }
    public long lapGapMillis() { return lapGapMillis; }
    public double maxPlausibleSpeedKmh() { return maxPlausibleSpeedKmh; }

    /** La mostra es fa servir amb aquest perfil: precisió desconeguda o ≤ el màxim (R19). */
    public boolean accepts(TelemetrySample sample) {
        return sample.accuracyMeters() == null || sample.accuracyMeters() <= maxAccuracyMeters;
    }
}
