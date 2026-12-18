package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.List;

import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TrackGeometry;

/**
 * Rellena el rango de velocidad de las vueltas guardadas sin él (R14, C6) <b>sin volver a
 * cronometrar</b>: las vueltas, sus tiempos y su validez no cambian.
 *
 * <p>El rango de cada vuelta pendiente sale de la velocidad plausible (sin picos, R3) en el inicio
 * y el final guardados, interpolada por tiempo, y de las muestras de entre medio. La parada (R24)
 * se busca en toda la grabación. Las vueltas que ya tienen rango se copian tal cual.
 */
public final class LapSpeedBackfill {

    private LapSpeedBackfill() {}

    public static LapTiming fill(LapTiming timing, Telemetry telemetry, TrackGeometry geometry) {
        if (timing.laps().stream().noneMatch(lap -> lap.speed() == null)) return timing;
        // El Track solo da la distancia recorrida y el perfil de velocidad: no se cronometra.
        // El sentido no importa: TrackGeometry.reversed() conserva path(0), el origen de la proyección.
        LapTimer.Track track = new LapTimer.Track(telemetry, geometry);
        List<Lap> laps = new ArrayList<>(timing.laps().size());
        for (Lap lap : timing.laps()) {
            laps.add(lap.speed() == null ? filled(lap, track) : lap);
        }
        return new LapTiming(laps, timing.sectorCount(), timing.reversedDirection());
    }

    private static Lap filled(Lap lap, LapTimer.Track track) {
        SpeedProfile profile = track.profile;
        long from = lap.startedAt().toEpochMilli();
        long to = lap.endedAt().toEpochMilli();
        DoubleSummaryStatistics speeds = new DoubleSummaryStatistics();
        profile.plausibleKmhAt(from).ifPresent(speeds);
        List<TelemetrySample> samples = track.samples;
        for (int i = 0; i < samples.size(); i++) {
            long t = samples.get(i).timeMillis();
            if (t > from && t < to) profile.plausibleKmh(i).ifPresent(speeds);
        }
        profile.plausibleKmhAt(to).ifPresent(speeds);
        SpeedRange speed = speeds.getCount() == 0
            ? null
            : new SpeedRange(LapTimer.roundSpeed(speeds.getMin()), LapTimer.roundSpeed(speeds.getMax()));
        return new Lap(lap.number(), lap.startedAt(), lap.durationMillis(), lap.sectorMillis(), lap.distanceMeters(),
            lap.validity(), speed, speed == null ? null : profile.hasStop(from, to));
    }
}
