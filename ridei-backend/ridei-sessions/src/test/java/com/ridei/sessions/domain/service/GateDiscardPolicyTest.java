package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.TrackId;

class GateDiscardPolicyTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final TrackId TRACK = TrackId.of("20000000-0000-4000-8000-000000000001");
    private static final RiderId P = RiderId.of("50000000-0000-4000-8000-000000000001");
    private static final RiderId Q = RiderId.of("50000000-0000-4000-8000-000000000002");
    private static final RiderId R = RiderId.of("50000000-0000-4000-8000-000000000003");
    private static final RiderId S = RiderId.of("50000000-0000-4000-8000-000000000004");

    private static GateDiscard discard(RiderId rider, double x, GateDiscardReason reason, Duration ago) {
        return new GateDiscard(TRACK, rider, MoiaFixture.at(x - 6, 0), MoiaFixture.at(x + 6, 0), reason, NOW.minus(ago));
    }

    private static boolean excludes(List<GeoPoint> centers, double x) {
        GeoPoint point = MoiaFixture.at(x, 0);
        return centers.stream().anyMatch(c -> MoiaFixture.PLANE.toPlane(c).minus(MoiaFixture.PLANE.toPlane(point)).length() < 1);
    }

    @Test
    @DisplayName("END-52 a — P ha descartat X fa 10 dies: a P no se li torna a proposar X; als altres sí")
    void ownDiscard() {
        List<GateDiscard> discards = List.of(discard(P, 0, GateDiscardReason.NOT_THE_START, Duration.ofDays(10)));

        assertThat(excludes(GateDiscardPolicy.excludedCenters(discards, P, NOW, SETTINGS), 0)).isTrue();
        assertThat(GateDiscardPolicy.excludedCenters(discards, S, NOW, SETTINGS)).isEmpty();
    }

    @Test
    @DisplayName("END-52 b — Q l'ha descartada amb \"ara no\": no se li proposa durant 30 dies, després sí")
    void notNowLasts30Days() {
        assertThat(GateDiscardPolicy.excludedCenters(List.of(discard(Q, 0, GateDiscardReason.NOT_NOW, Duration.ofDays(29))), Q, NOW, SETTINGS))
            .hasSize(1);
        assertThat(GateDiscardPolicy.excludedCenters(List.of(discard(Q, 0, GateDiscardReason.NOT_NOW, Duration.ofDays(31))), Q, NOW, SETTINGS))
            .isEmpty();
    }

    @Test
    @DisplayName("END-52 c — amb 2 pilots \"no és la sortida\" (a menys de 50 m), no es proposa a ningú i surt a la cua; els \"ara no\" no compten")
    void twoRidersDiscardForEveryone() {
        List<GateDiscard> discards = List.of(
            discard(P, 0, GateDiscardReason.NOT_THE_START, Duration.ofDays(60)),
            discard(Q, 3, GateDiscardReason.NOT_NOW, Duration.ofDays(1)),
            discard(R, 20, GateDiscardReason.NOT_THE_START, Duration.ofDays(1)));

        assertThat(excludes(GateDiscardPolicy.excludedCenters(discards, S, NOW, SETTINGS), 0)).isTrue();
        assertThat(GateDiscardPolicy.discardedForEveryone(discards, SETTINGS)).hasSize(1);

        List<GateDiscard> onlyOne = List.of(
            discard(P, 0, GateDiscardReason.NOT_THE_START, Duration.ofDays(1)),
            discard(Q, 3, GateDiscardReason.NOT_NOW, Duration.ofDays(1)));
        assertThat(GateDiscardPolicy.excludedCenters(onlyOne, S, NOW, SETTINGS)).isEmpty();
        assertThat(GateDiscardPolicy.discardedForEveryone(onlyOne, SETTINGS)).isEmpty();
    }
}
