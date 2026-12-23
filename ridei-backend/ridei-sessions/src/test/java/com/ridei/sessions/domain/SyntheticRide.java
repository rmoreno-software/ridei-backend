package com.ridei.sessions.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Constructor de traces sintètiques curtes a 1 Hz per als criteris que no són el cas de Moià: es
 * va afegint trossos (rodar en línia recta, quedar-se quiet, un forat) i cada mostra porta soroll
 * de posició uniforme dins d'un cercle. Llavor fixa.
 */
public final class SyntheticRide {

    public static final Instant START = Instant.parse("2026-06-14T08:00:00Z");
    private static final PlanarProjection PLANE = PlanarProjection.around(GeoPoint.of(41.70, 1.90));

    private final Random random;
    private final List<TelemetrySample> samples = new ArrayList<>();
    private long second;
    private Vector position = new Vector(0, 0);
    private double heading = 0;
    private double noiseMeters = 5;
    private Double altitude;

    public SyntheticRide(long seed) {
        this.random = new Random(seed);
    }

    public SyntheticRide noise(double meters) {
        this.noiseMeters = meters;
        return this;
    }

    public SyntheticRide altitude(Double meters) {
        this.altitude = meters;
        return this;
    }

    /** Roda {@code seconds} en línia recta a {@code kmh} (Doppler = velocitat real). */
    public SyntheticRide ride(long seconds, double kmh) {
        return ride(seconds, kmh, kmh, kmh);
    }

    /** Roda amb velocitat real {@code kmh}, però el GPS dona una Doppler aleatòria entre {@code dopplerMin} i {@code dopplerMax}. */
    public SyntheticRide ride(long seconds, double kmh, double dopplerMin, double dopplerMax) {
        double step = kmh / 3.6;
        for (long s = 0; s < seconds; s++) {
            add(dopplerMin + (dopplerMax - dopplerMin) * random.nextDouble());
            position = position.plus(new Vector(Math.sin(heading) * step, Math.cos(heading) * step));
            second++;
        }
        return this;
    }

    /** Quiet {@code seconds}: la Doppler la tria {@code doppler}. */
    public SyntheticRide still(long seconds, DopplerSource doppler) {
        for (long s = 0; s < seconds; s++) {
            add(doppler.next(random));
            second++;
        }
        return this;
    }

    public SyntheticRide still(long seconds) {
        return still(seconds, r -> 0.0);
    }

    /** Un forat de {@code seconds} sense mostres; el pilot reapareix a {@code meters} en la direcció de la marxa. */
    public SyntheticRide gap(long seconds, double meters) {
        position = position.plus(new Vector(Math.sin(heading) * meters, Math.cos(heading) * meters));
        second += seconds;
        return this;
    }

    public SyntheticRide turn(double degrees) {
        heading += Math.toRadians(degrees);
        return this;
    }

    /** Mostra exactament en aquest punt, amb aquesta precisió (sense soroll). */
    public SyntheticRide exact(double accuracyMeters) {
        samples.add(new TelemetrySample(START.toEpochMilli() + second * 1000, PLANE.toGeo(position), 10.0, accuracyMeters, null,
            altitude, null, null));
        second++;
        return this;
    }

    public long elapsedSeconds() {
        return second;
    }

    public Instant now() {
        return START.plusSeconds(second);
    }

    public List<TelemetrySample> samples() {
        return List.copyOf(samples);
    }

    private void add(double dopplerKmh) {
        double r = noiseMeters * Math.sqrt(random.nextDouble());
        double theta = 2 * Math.PI * random.nextDouble();
        Vector noisy = position.plus(new Vector(r * Math.cos(theta), r * Math.sin(theta)));
        samples.add(new TelemetrySample(START.toEpochMilli() + second * 1000, PLANE.toGeo(noisy), dopplerKmh / 3.6,
            8.0, null, altitude, null, null));
    }

    @FunctionalInterface
    public interface DopplerSource {
        double next(Random random);
    }
}
