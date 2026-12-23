package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.List;

import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Creuaments d'una línia (porta o proposta) per la traça (R27; pla §0.5). Es fa servir per a les
 * voltes de xarxa, la proposta de porta, la marca i els recomptes de sentit (R88).
 *
 * <ul>
 *   <li>Intersecció del tram entre cada parell de mostres consecutives amb la línia, sense
 *       allargar-la. L'instant s'interpola dins del tram.</li>
 *   <li>Sentit: {@code GATE} si l'extrem esquerre de la línia queda a l'esquerra del pilot.</li>
 *   <li>Un creuament dins d'un forat més llarg que el forat de volta del perfil queda "sense
 *       temps" (R69).</li>
 *   <li>Un creuament a menys de {@code crossingDebounceMeters} de recorregut de l'últim que s'ha
 *       comptat, en qualsevol sentit, és un rebot del GPS i s'ignora.</li>
 * </ul>
 */
public final class GateCrossingDetector {

    private GateCrossingDetector() {}

    /**
     * @param timeMillis     instant interpolat
     * @param segment        índex de la mostra d'abans del creuament
     * @param traveledMeters recorregut des de la primera mostra fins al creuament
     */
    public record Crossing(long timeMillis, LapDirection direction, boolean timeless, int segment, double traveledMeters) {}

    public static List<Crossing> detect(List<TelemetrySample> samples, Gate line, ProcessingProfile profile, ProcessingSettings settings) {
        if (line == null || samples.size() < 2) return List.of();
        PlanarProjection projection = PlanarProjection.around(line.left());
        Vector[] plane = samples.stream().map(s -> projection.toPlane(s.position())).toArray(Vector[]::new);
        double[] traveled = traveled(samples, plane);
        Gate.OnPlane gate = line.onPlane(projection);
        List<Crossing> crossings = new ArrayList<>();
        double lastCounted = Double.NEGATIVE_INFINITY;
        for (int i = 0; i + 1 < samples.size(); i++) {
            Gate.Crossing crossing = gate.crossing(plane[i], plane[i + 1]);
            if (crossing == null) continue;
            double at = traveled[i] + crossing.fraction() * (traveled[i + 1] - traveled[i]);
            if (at - lastCounted < settings.crossingDebounceMeters()) continue;
            long t0 = samples.get(i).timeMillis();
            long t1 = samples.get(i + 1).timeMillis();
            long time = Math.round(t0 + crossing.fraction() * (t1 - t0));
            crossings.add(new Crossing(time, crossing.forward() ? LapDirection.GATE : LapDirection.REVERSE,
                t1 - t0 > profile.lapGapMillis(), i, at));
            lastCounted = at;
        }
        return crossings;
    }

    /** Recorregut acumulat: Doppler integrada si totes dues mostres en tenen; si no, la recta (com {@code LapTimer}). */
    static double[] traveled(List<TelemetrySample> samples, Vector[] plane) {
        double[] traveled = new double[samples.size()];
        for (int i = 1; i < samples.size(); i++) {
            TelemetrySample previous = samples.get(i - 1);
            TelemetrySample current = samples.get(i);
            double step;
            long dt = current.timeMillis() - previous.timeMillis();
            if (previous.speedMps() != null && current.speedMps() != null && dt <= 5_000) {
                step = (previous.speedMps() + current.speedMps()) / 2 * dt / 1000.0;
            } else {
                step = plane[i].minus(plane[i - 1]).length();
            }
            traveled[i] = traveled[i - 1] + step;
        }
        return traveled;
    }
}
