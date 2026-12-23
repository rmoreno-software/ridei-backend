package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.domain.service.VenueAssociator.Outcome;

/** Coordenades locals de Moià (metres). Cap mostra és parada: tot el temps és en moviment. */
class VenueAssociatorTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();
    private static final long T0 = MoiaFixture.START.toEpochMilli();

    private static Polygon square(double cx, double cy, double half) {
        return Polygon.of(List.of(MoiaFixture.at(cx - half, cy - half), MoiaFixture.at(cx + half, cy - half),
            MoiaFixture.at(cx + half, cy + half), MoiaFixture.at(cx - half, cy + half)));
    }

    private static SiteTrack track(String name, Polygon area) {
        return new SiteTrack(new TrackRef(TrackId.of(UUID.randomUUID().toString()), name, "ENDURO", TrackType.TRAIL_NETWORK),
            area, null, false, List.of());
    }

    private static SiteVenue venue(String name, double pinX, double pinY, Polygon perimeter, SiteTrack... tracks) {
        return new SiteVenue(new VenueRef(VenueId.of(UUID.randomUUID().toString()), name), MoiaFixture.at(pinX, pinY), perimeter, null,
            List.of(tracks));
    }

    /** {@code seconds[k]} segons quiet a {@code points[k]} (1 Hz, Doppler 5 m/s: compta com a moviment). */
    private static List<TelemetrySample> at(double[][] points, int... seconds) {
        List<TelemetrySample> samples = new ArrayList<>();
        long t = T0;
        for (int k = 0; k < points.length; k++) {
            for (int s = 0; s < seconds[k]; s++) {
                samples.add(new TelemetrySample(t, MoiaFixture.at(points[k][0], points[k][1]), 5.0, 8.0, null));
                t += 1000;
            }
        }
        return samples;
    }

    private static Outcome associate(List<TelemetrySample> samples, SiteVenue... venues) {
        return VenueAssociator.associate(samples, List.of(), List.of(venues), SETTINGS);
    }

    @Test
    @DisplayName("END-16 a — dins del perímetre, l'única pista candidata segons les àrees és la de la sessió")
    void onlyCandidateTrack() {
        SiteTrack inside = track("Corriols", square(0, 0, 500));
        SiteTrack elsewhere = track("Motocròs", square(3000, 3000, 200));
        SiteVenue moia = venue("Moià", 0, 0, square(0, 0, 5000), inside, elsewhere);

        Outcome outcome = associate(at(new double[][] {{0, 0}}, 600), moia);

        assertThat(outcome.status()).isEqualTo(AssociationStatus.ASSOCIATED);
        assertThat(outcome.track()).isEqualTo(inside);
    }

    @Test
    @DisplayName("END-16 b, END-18 — a 1,5 km i a 2,0 km exactes del pin d'un recinte sense perímetre: es detecta el recinte")
    void pinWithinTwoKilometres() {
        SiteVenue noPerimeter = venue("Sense perímetre", 0, 0, null, track("Única", null));

        assertThat(associate(at(new double[][] {{1500, 0}}, 600), noPerimeter).venue()).isEqualTo(noPerimeter);
        assertThat(associate(at(new double[][] {{0, 2000}}, 600), noPerimeter).venue()).isEqualTo(noPerimeter);
    }

    @Test
    @DisplayName("END-16 c — a 3 km del pin de l'únic recinte proper, sense perímetre: sessió sense recinte, amb un pin suggerit")
    void tooFarFromThePin() {
        Outcome outcome = associate(at(new double[][] {{3000, 0}}, 600), venue("Lluny", 0, 0, null, track("Única", null)));

        assertThat(outcome.status()).isEqualTo(AssociationStatus.NO_VENUE);
        assertThat(outcome.venue()).isNull();
        assertThat(MoiaFixture.PLANE.toPlane(outcome.suggestedPin()).x()).isCloseTo(3000, org.assertj.core.api.Assertions.within(1.0));
    }

    @Test
    @DisplayName("END-16 e — dins del perímetre de R1 i a 800 m del pin de R2 sense perímetre: R1")
    void perimeterWinsOverPin() {
        SiteVenue r1 = venue("R1", 0, 0, square(0, 0, 1000), track("A", null));
        SiteVenue r2 = venue("R2", 800, 0, null, track("B", null));

        assertThat(associate(at(new double[][] {{0, 0}}, 600), r2, r1).venue()).isEqualTo(r1);
    }

    @Test
    @DisplayName("END-20 — 35 % del temps en moviment fora del perímetre: fora del recinte; el 30 % exacte, no")
    void outsideVenueIsStrictlyAboveThirtyPercent() {
        SiteVenue r1 = venue("R1", 0, 0, square(0, 0, 1000), track("A", null));
        double[][] inOut = {{0, 0}, {5000, 0}};

        assertThat(VenueAssociator.outsideVenue(at(inOut, 651, 350), List.of(), r1, SETTINGS)).isTrue();
        assertThat(VenueAssociator.outsideVenue(at(inOut, 701, 300), List.of(), r1, SETTINGS)).isFalse();
        assertThat(VenueAssociator.outsideVenue(at(inOut, 701, 300), List.of(), venue("Sense", 0, 0, null), SETTINGS)).isFalse();
    }

    @Test
    @DisplayName("END-75 a — 60 % dins de R1 amb dues pistes sense àrees: R1, pendent de triar pista i fora del recinte")
    void majorityButNoTrack() {
        SiteVenue r1 = venue("R1", 0, 0, square(0, 0, 1000), track("A", null), track("B", null));

        Outcome outcome = associate(at(new double[][] {{0, 0}, {5000, 0}}, 601, 400), r1);

        assertThat(outcome.venue()).isEqualTo(r1);
        assertThat(outcome.status()).isEqualTo(AssociationStatus.PENDING_TRACK);
        assertThat(outcome.track()).isNull();
        assertThat(VenueAssociator.outsideVenue(at(new double[][] {{0, 0}, {5000, 0}}, 601, 400), List.of(), r1, SETTINGS)).isTrue();
    }

    @Test
    @DisplayName("END-75 b — 40 % a R1 i 40 % a R2: sense recinte")
    void noVenueReachesHalf() {
        SiteVenue r1 = venue("R1", 0, 0, square(0, 0, 1000), track("A", null));
        SiteVenue r2 = venue("R2", 10_000, 0, square(10_000, 0, 1000), track("B", null));

        Outcome outcome = associate(at(new double[][] {{0, 0}, {10_000, 0}, {5000, 5000}}, 400, 400, 200), r1, r2);

        assertThat(outcome.status()).isEqualTo(AssociationStatus.NO_VENUE);
    }

    @Test
    @DisplayName("R13 — dos recintes amb perímetre que contenen el mateix percentatge: empat, i el pilot tria")
    void tie() {
        SiteVenue r1 = venue("R1", 0, 0, square(0, 0, 1000), track("A", null));
        SiteVenue r2 = venue("R2", 500, 0, square(500, 0, 1000), track("B", null));

        Outcome outcome = associate(at(new double[][] {{200, 0}}, 600), r1, r2);

        assertThat(outcome.status()).isEqualTo(AssociationStatus.VENUE_TIE);
        assertThat(outcome.tied()).containsExactlyInAnyOrder(r1, r2);
        assertThat(outcome.venue()).isNull();
    }

    @Test
    @DisplayName("R62 — l'àrea d'una pista amb el 50 % del temps en moviment decideix la pista")
    void areaDecidesTheTrack() {
        SiteTrack a = track("A", square(0, 0, 300));
        SiteTrack b = track("B", square(600, 0, 300));
        SiteVenue r1 = venue("R1", 0, 0, square(0, 0, 3000), a, b);

        Outcome outcome = associate(at(new double[][] {{0, 0}, {600, 0}}, 601, 400), r1);

        assertThat(outcome.track()).isEqualTo(a);
        assertThat(outcome.status()).isEqualTo(AssociationStatus.ASSOCIATED);
    }
}
