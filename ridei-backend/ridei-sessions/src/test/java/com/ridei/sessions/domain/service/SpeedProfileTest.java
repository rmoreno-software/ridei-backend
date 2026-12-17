package com.ridei.sessions.domain.service;

import static com.ridei.sessions.domain.SpeedFixture.GEOMETRY;
import static com.ridei.sessions.domain.SpeedFixture.PLANE;
import static com.ridei.sessions.domain.SpeedFixture.START_MILLIS;
import static com.ridei.sessions.domain.SpeedFixture.throughFloat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

/** §0 del pla aislado: velocidad de cada muestra, picos de GPS, tiradas lentas y paradas. */
class SpeedProfileTest {

    @Test
    @DisplayName("VEL-01 — una velocidad Doppler de 50 m/s son 180,0 km/h")
    void dopplerInKmh() {
        Line line = new Line(1000).cruise(180, 3);

        assertThat(profile(line).rawKmh(1)).isCloseTo(180.0, within(1e-9));
    }

    @Test
    @DisplayName("VEL-02 — 120 m/s exactos son 432,0 km/h; -1, sin valor y 130 m/s usan la posición (R3)")
    void invalidDopplerFallsBackToPositions() {
        List<TelemetrySample> samples = new ArrayList<>();
        Double[] reported = {40.0, -1.0, null, 130.0, 120.0, 40.0};
        for (int i = 0; i < reported.length; i++) {
            var p = PLANE.toGeo(new Vector(40.0 * i, 0));
            TelemetrySample.fromLogger(START_MILLIS + 1000L * i, p.latitude(), p.longitude(), reported[i], 5.0, null).ifPresent(samples::add);
        }

        SpeedProfile profile = profile(samples);

        assertThat(samples).hasSize(6);
        // 40 m antes y 40 m después en 2 s: 144 km/h, no lo que envió el móvil
        IntStream.of(1, 2, 3).forEach(i -> assertThat(profile.rawKmh(i)).isCloseTo(144.0, within(1e-6)));
        assertThat(profile.rawKmh(4)).isCloseTo(432.0, within(1e-9));
    }

    @Test
    @DisplayName("VEL-03 — sin Doppler, 50 m + 50 m en 2 s son 180,0 km/h")
    void speedFromPositions() {
        Line line = new Line(1000).at(0, 150.0).at(50, null).at(100, 150.0);

        assertThat(profile(line).rawKmh(1)).isCloseTo(180.0, within(1e-6));
    }

    @Test
    @DisplayName("VEL-50 — 245,0 entre 238 y 240 y 148,0 entre 152 y 150 no son picos: rango (148,0–245,0)")
    void plausibleComputedSpeedsCount() {
        Line line = new Line(1000).cruise(200, 3)
            .move(60, 238.0).move(245 / 3.6, null).move(245 / 3.6, 240.0)
            .cruise(220, 3)
            .move(50, 152.0).move(148 / 3.6, null).move(148 / 3.6, 150.0)
            .cruise(170, 3);
        SpeedProfile profile = profile(line);

        assertThat(profile.rawKmh(4)).isCloseTo(245.0, within(1e-6));
        assertThat(profile.rawKmh(10)).isCloseTo(148.0, within(1e-6));
        assertThat(profile.isSpike(4)).isFalse();
        assertThat(profile.isSpike(10)).isFalse();
        assertThat(plausibleRange(profile)).isEqualTo(new SpeedRange(148.0, 245.0));
    }

    @Test
    @DisplayName("VEL-51 — GPS congelado 2 s (95, 0, 410): el 410 es un pico alto y el 0 uno bajo, rango (60,0–250,0)")
    void frozenGps() {
        Line line = new Line(1000).cruise(60, 1).cruise(250, 1).cruise(200, 2)
            .move(95 / 3.6 * 2, null).move(0, null).move(0, null)
            .move(410 / 3.6 * 2, 200.0).cruise(200, 3);
        SpeedProfile profile = profile(line);

        assertThat(profile.rawKmh(4)).isCloseTo(95.0, within(1e-6));
        assertThat(profile.rawKmh(5)).isZero();
        assertThat(profile.rawKmh(6)).isCloseTo(410.0, within(1e-6));
        assertThat(profile.isSpike(4)).isFalse();
        assertThat(profile.isSpike(5)).isTrue();
        assertThat(profile.isSpike(6)).isTrue();
        assertThat(profile.stops()).isEmpty();
        assertThat(plausibleRange(profile)).isEqualTo(new SpeedRange(60.0, 250.0));
    }

    @Test
    @DisplayName("VEL-61 — posición repetida 6 s (100, 0×5, 420): la tirada lenta dura 4 s, son picos y no hay parada")
    void repeatedPositionWithAShortSlowRun() {
        Line line = new Line(1000).cruise(60, 1).cruise(250, 1).cruise(200, 2)
            .move(100 / 3.6 * 2, null).move(0, null).move(0, null).move(0, null).move(0, null).move(0, null).move(0, null)
            .move(420 / 3.6 * 2, 200.0).cruise(200, 3);
        SpeedProfile profile = profile(line);

        assertThat(profile.rawKmh(4)).isCloseTo(100.0, within(1e-6));
        IntStream.rangeClosed(5, 9).forEach(i -> assertThat(profile.rawKmh(i)).isZero());
        assertThat(profile.rawKmh(10)).isCloseTo(420.0, within(1e-6));
        IntStream.rangeClosed(5, 10).forEach(i -> assertThat(profile.isSpike(i)).as("muestra %d", i).isTrue());
        assertThat(profile.stops()).isEmpty();
        assertThat(plausibleRange(profile)).isEqualTo(new SpeedRange(60.0, 250.0));
    }

    @Test
    @DisplayName("VEL-52 — sin Doppler, el salto y sus dos vecinas son picos: la máxima es como mucho 240,0")
    void spikeInALapWithoutDoppler() {
        Line line = new Line(1000);
        double[] speeds = {70, 100, 150, 200, 240, 240, 200, 200, 200, 150, 100, 70};
        for (double kmh : speeds) line.move(kmh / 3.6, null);
        // la muestra 7 salta de lado hasta que su R3 es 360 km/h
        line.lateral(7, Math.sqrt(100 * 100 - Math.pow(200 / 3.6, 2)));
        SpeedProfile profile = profile(line);

        assertThat(profile.rawKmh(7)).isCloseTo(360.0, within(0.5));
        assertThat(profile.rawKmh(6)).isGreaterThan(240.0);
        assertThat(profile.rawKmh(8)).isGreaterThan(240.0);
        IntStream.of(6, 7, 8).forEach(i -> assertThat(profile.isSpike(i)).as("muestra %d", i).isTrue());
        assertThat(plausibleRange(profile).maxKmh()).isLessThanOrEqualTo(240.0);
    }

    @Test
    @DisplayName("VEL-59 — posición repetida 30 s sin Doppler: es una parada real, no picos")
    void realStopWithoutDoppler() {
        Line line = new Line(1000).cruise(100, 5).move(10, null);
        for (int i = 0; i < 30; i++) line.move(0, null);
        line.move(20, 100.0).cruise(100, 5);
        SpeedProfile profile = profile(line);

        // la primera repetida da 18 km/h y la última 36 km/h (R3 con la vecina que se mueve)
        assertThat(profile.stops()).hasSize(1);
        assertThat(profile.stops().get(0).toMillis() - profile.stops().get(0).fromMillis()).isEqualTo(28_000);
        IntStream.rangeClosed(6, 34).forEach(i -> assertThat(profile.plausibleKmh(i)).as("muestra %d", i).hasValue(0.0));
    }

    @Test
    @DisplayName("VEL-37 — tiradas por debajo de 10 km/h: 5,0 s es parada, 4,9 s no")
    void stopNeedsFiveSeconds() {
        assertThat(slowRun(51, 4.0, false).stops()).hasSize(1);
        assertThat(slowRun(50, 6.0, false).stops()).isEmpty();
    }

    @Test
    @DisplayName("VEL-37 — 10,0 km/h exactos durante 8 s no es parada y 9,96 km/h durante 6 s sí, también tras pasar por float")
    void tenKmhIsNotBelowTen() {
        for (boolean asStored : new boolean[] {false, true}) {
            assertThat(slowRun(81, 10.0, asStored).stops()).as("10,0 km/h, float=%s", asStored).isEmpty();
            assertThat(slowRun(61, 9.96, asStored).stops()).as("9,96 km/h, float=%s", asStored).hasSize(1);
        }
    }

    @Test
    @DisplayName("Una muestra Doppler lenta en una tirada corta no es un pico (VEL-37 B)")
    void slowDopplerIsNeverASpike() {
        SpeedProfile profile = slowRun(10, 4.0, false);

        assertThat(profile.stops()).isEmpty();
        IntStream.range(0, profile.size()).forEach(i -> assertThat(profile.isSpike(i)).isFalse());
    }

    @Test
    @DisplayName("Una horquilla a 1 Hz (R = 15 m, 60 km/h) sin Doppler no es un pico (D1)")
    void hairpinAt1HzIsNotASpike() {
        Line line = new Line(1000);
        double step = 60 / 3.6 / 15;
        for (int i = 0; i < 7; i++) line.point(15 * Math.cos(i * step), 15 * Math.sin(i * step), null);
        SpeedProfile profile = profile(line);

        IntStream.range(0, 7).forEach(i -> assertThat(profile.isSpike(i)).as("muestra %d", i).isFalse());
    }

    @Test
    @DisplayName("Un salto lateral de 10 m a 10 Hz y 250 km/h sin Doppler es un pico (D1)")
    void tenMeterJumpAt10HzIsASpike() {
        Line line = new Line(100);
        for (int i = 0; i < 20; i++) line.move(250 / 3.6 / 10, null);
        line.lateral(10, 10);
        SpeedProfile profile = profile(line);

        assertThat(profile.isSpike(10)).isTrue();
        assertThat(profile.isSpike(3)).isFalse();
        assertThat(profile.isSpike(16)).isFalse();
    }

    @Test
    @DisplayName("La velocidad en un paso usa la otra muestra si una es un pico, y ninguna si lo son las dos (D2)")
    void crossingNextToASpike() {
        Line line = new Line(1000).cruise(100, 2).move(95 / 3.6 * 2, null).move(0, null).move(0, null)
            .move(410 / 3.6 * 2, 200.0).cruise(200, 2);
        SpeedProfile profile = profile(line);

        // muestras: 0–1 a 100, 2 a 95 (plausible), 3 a 0 (pico bajo), 4 a 410 (pico alto), 5 a 200
        assertThat(profile.plausibleKmhBetween(1, 0.5).getAsDouble()).isCloseTo(97.5, within(1e-6));
        assertThat(profile.plausibleKmhBetween(2, 0.5).getAsDouble()).isCloseTo(95.0, within(1e-6));
        assertThat(profile.plausibleKmhBetween(3, 0.5)).isEmpty();
        assertThat(profile.plausibleKmhBetween(4, 0.25).getAsDouble()).isCloseTo(200.0, within(1e-6));
    }

    // ── Utilidades ──────────────────────────────────────────────────────────────────────

    /** Tirada de {@code samples} muestras a {@code kmh} a 10 Hz, entre dos tramos a 100 km/h. */
    private static SpeedProfile slowRun(int samples, double kmh, boolean asStored) {
        Line line = new Line(100).cruise(100, 20).cruise(kmh, samples).cruise(100, 20);
        return profile(asStored ? throughFloat(line.samples) : line.samples);
    }

    static SpeedProfile profile(Line line) {
        return profile(line.samples);
    }

    static SpeedProfile profile(List<TelemetrySample> samples) {
        return new LapTimer.Track(Telemetry.reconstitute(samples), GEOMETRY).profile;
    }

    static SpeedRange plausibleRange(SpeedProfile profile) {
        DoubleSummaryStatistics stats = new DoubleSummaryStatistics();
        for (int i = 0; i < profile.size(); i++) profile.plausibleKmh(i).ifPresent(stats);
        return new SpeedRange(LapTimer.roundSpeed(stats.getMin()), LapTimer.roundSpeed(stats.getMax()));
    }

    /** Muestras sobre una recta (eje x del plano de la fixture), a un paso fijo. */
    static final class Line {
        final List<TelemetrySample> samples = new ArrayList<>();
        final List<double[]> points = new ArrayList<>();
        final List<Double> speeds = new ArrayList<>();
        private final long stepMillis;
        private double x;

        Line(long stepMillis) {
            this.stepMillis = stepMillis;
        }

        /** {@code n} muestras a velocidad constante, con Doppler. */
        Line cruise(double kmh, int n) {
            for (int i = 0; i < n; i++) move(samples.isEmpty() ? 0 : kmh / 3.6 * stepMillis / 1000, kmh);
            return this;
        }

        /** Avanza {@code meters} y añade una muestra ({@code kmh} = Doppler o {@code null}). */
        Line move(double meters, Double kmh) {
            x += meters;
            return point(x, 0, kmh);
        }

        Line at(double position, Double kmh) {
            x = position;
            return point(x, 0, kmh);
        }

        Line point(double px, double py, Double kmh) {
            points.add(new double[] {px, py});
            speeds.add(kmh);
            samples.add(new TelemetrySample(START_MILLIS + stepMillis * samples.size(), PLANE.toGeo(new Vector(px, py)),
                kmh == null ? null : kmh / 3.6, 5.0, null));
            return this;
        }

        /** Desplaza la muestra {@code index} {@code meters} hacia un lado (salto de GPS). */
        Line lateral(int index, double meters) {
            double[] p = points.get(index);
            Double kmh = speeds.get(index);
            samples.set(index, new TelemetrySample(START_MILLIS + stepMillis * index, PLANE.toGeo(new Vector(p[0], p[1] + meters)),
                kmh == null ? null : kmh / 3.6, 5.0, null));
            return this;
        }
    }
}
