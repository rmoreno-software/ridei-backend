package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.MoiaFixture.Altitude;
import com.ridei.sessions.domain.MoiaFixture.Leg;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.PlanarProjection.Vector;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;

class GateProposerTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();

    private static List<TelemetrySample> usable(List<TelemetrySample> raw) {
        return Telemetry.recorded(raw).samples().stream().filter(ProcessingProfile.OFF_ROAD::accepts).toList();
    }

    private static Optional<GateProposal> propose(List<TelemetrySample> samples, Polygon paddock, List<GeoPoint> excluded) {
        List<StopInterval> stops = OffRoadStopDetector.detect(samples, List.of(), ProcessingProfile.OFF_ROAD, SETTINGS);
        return GateProposer.propose(samples, stops, paddock, excluded, null, ProcessingProfile.OFF_ROAD, SETTINGS);
    }

    private static Vector center(GateProposal proposal) {
        Vector left = MoiaFixture.PLANE.toPlane(proposal.left());
        Vector right = MoiaFixture.PLANE.toPlane(proposal.right());
        return left.plus(right).times(0.5);
    }

    @Test
    @DisplayName("END-10 — Moià sense porta: es proposa una porta que talla el corriol entre y = −15 i +15, S→N, amb 5 creuaments i 3 voltes")
    void moiaProposal() {
        GateProposal proposal = propose(usable(MoiaFixture.session(Altitude.NONE)), Polygon.of(MoiaFixture.PADDOCK), List.of()).orElseThrow();

        Vector c = center(proposal);
        assertThat(c.x()).isCloseTo(0, within(6.0));
        assertThat(c.y()).isBetween(-15.0, 15.0);
        Vector left = MoiaFixture.PLANE.toPlane(proposal.left());
        Vector right = MoiaFixture.PLANE.toPlane(proposal.right());
        assertThat(left.x()).isLessThan(right.x());
        assertThat(proposal.crossingCount()).isEqualTo(5);
        assertThat(proposal.lapCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("END-44 — sense paddock: es proposa el punt més proper a l'inici i al final de la sessió")
    void closestToStartAndEndWithoutPaddock() {
        List<Vector> loop = List.of(new Vector(0, 0), new Vector(0, 1000), new Vector(-1000, 1000), new Vector(-1000, 0), new Vector(0, 0));
        List<Leg> legs = List.of(Leg.moving(loop, 600), Leg.moving(loop, 600), Leg.moving(loop, 600));

        GateProposal proposal = propose(usable(MoiaFixture.generate(legs, Altitude.NONE, 44)), null, List.of()).orElseThrow();

        assertThat(center(proposal).length()).isLessThan(60);
        assertThat(proposal.crossingCount()).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("END-52 a — al pilot que ha descartat X no se li torna a proposar a menys de 50 m, però sí un punt clarament diferent")
    void discardedPointIsAvoided() {
        GeoPoint x = MoiaFixture.at(0, 0);

        GateProposal proposal = propose(usable(MoiaFixture.session(Altitude.NONE)), Polygon.of(MoiaFixture.PADDOCK), List.of(x)).orElseThrow();

        assertThat(center(proposal).length()).isGreaterThan(50);
        assertThat(proposal.crossingCount()).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("END-09 — una sessió que no passa mai dues vegades pel mateix punt amb el mateix rumb no té proposta")
    void noRepeatedPointNoProposal() {
        List<Leg> legs = List.of(Leg.moving(List.of(new Vector(0, 0), new Vector(0, 5000), new Vector(5000, 5000)), 1500));

        assertThat(propose(usable(MoiaFixture.generate(legs, Altitude.NONE, 9)), null, List.of())).isEmpty();
    }
}
