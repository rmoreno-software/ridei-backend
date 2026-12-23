package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.List;

import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Desnivell positiu (R25, pla §0.4): mitjana mòbil centrada per temps de l'altitud de la font
 * triada i histèresi. Es guarda un nivell de referència: si l'altitud suavitzada el supera en ≥ h,
 * el guany suma la diferència i la referència puja; si queda ≥ h per sota, la referència baixa
 * sense sumar.
 */
public final class ElevationGainFilter {

    private ElevationGainFilter() {}

    /** Metres de desnivell positiu, arrodonits; {@code null} si la font és {@code NONE} o no hi ha cap mostra amb altitud. */
    public static Long gain(List<TelemetrySample> samples, AltitudeSource source, ProcessingSettings settings) {
        if (source == null || source == AltitudeSource.NONE) return null;
        long window = source == AltitudeSource.BAROMETER ? settings.barometerWindowMillis() : settings.gpsAltitudeWindowMillis();
        double hysteresis = source == AltitudeSource.BAROMETER ? settings.barometerHysteresisMeters() : settings.gpsAltitudeHysteresisMeters();

        List<long[]> times = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        for (TelemetrySample s : samples) {
            Double altitude = source == AltitudeSource.BAROMETER ? s.barometricAltitudeMeters() : s.altitudeMeters();
            if (altitude == null) continue;
            times.add(new long[] {s.timeMillis()});
            values.add(altitude);
        }
        if (values.isEmpty()) return null;

        int n = values.size();
        double[] prefix = new double[n + 1];
        for (int i = 0; i < n; i++) prefix[i + 1] = prefix[i] + values.get(i);
        double gain = 0;
        double reference = Double.NaN;
        int lo = 0, hi = 0;
        for (int i = 0; i < n; i++) {
            long t = times.get(i)[0];
            while (times.get(lo)[0] < t - window / 2) lo++;
            while (hi + 1 < n && times.get(hi + 1)[0] <= t + window / 2) hi++;
            double smoothed = (prefix[hi + 1] - prefix[lo]) / (hi + 1 - lo);
            if (Double.isNaN(reference)) {
                reference = smoothed;
            } else if (smoothed - reference >= hysteresis) {
                gain += smoothed - reference;
                reference = smoothed;
            } else if (reference - smoothed >= hysteresis) {
                reference = smoothed;
            }
        }
        return Math.round(gain);
    }
}
