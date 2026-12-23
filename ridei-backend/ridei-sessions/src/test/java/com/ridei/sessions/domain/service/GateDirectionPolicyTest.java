package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;

class GateDirectionPolicyTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final TrackId TRACK = TrackId.of("20000000-0000-4000-8000-000000000001");
    private static final UUID GATE = UUID.fromString("30000000-0000-4000-8000-000000000001");

    private static final LapDirection SN = LapDirection.GATE;
    private static final LapDirection NS = LapDirection.REVERSE;

    private final List<GateCrossingRecord> crossings = new ArrayList<>();

    private void rider(int gate, int reverse, Duration ago) {
        RiderId rider = RiderId.of(UUID.randomUUID().toString());
        for (int i = 0; i < gate; i++) crossings.add(record(rider, SN, ago));
        for (int i = 0; i < reverse; i++) crossings.add(record(rider, NS, ago));
    }

    private static GateCrossingRecord record(RiderId rider, LapDirection direction, Duration ago) {
        return new GateCrossingRecord(SessionId.newId(), rider, TRACK, GATE, NOW.minus(ago), direction);
    }

    @Test
    @DisplayName("END-87 b — 3 creuaments S→N i 1 N→S en diverses sessions: la porta es marca S→N")
    void majorityOfTheRider() {
        assertThat(GateDirectionPolicy.majority(List.of(SN, NS, SN, SN))).contains(SN);
    }

    @Test
    @DisplayName("END-87 c — una sola passada (o un empat): no hi ha sentit majoritari i el tria el pilot")
    void notEnoughToDecide() {
        assertThat(GateDirectionPolicy.majority(List.of(SN))).isEmpty();
        assertThat(GateDirectionPolicy.majority(List.of(SN, NS))).isEmpty();
    }

    /** Cas (d): 4 pilots, 12 creuaments, 3 majoritàriament N→S. */
    private void caseD(Duration ago) {
        rider(0, 3, ago);
        rider(1, 2, ago);
        rider(0, 3, ago);
        rider(3, 0, ago);
    }

    @Test
    @DisplayName("END-87 d — 4 pilots i 12 creuaments, 3 majoritàriament N→S: avís de girar (75 % dels pilots)")
    void flipWarning() {
        caseD(Duration.ofDays(10));

        assertThat(GateDirectionPolicy.review(crossings, NOW, null, SETTINGS))
            .hasValueSatisfying(w -> {
                assertThat(w.riderCount()).isEqualTo(4);
                assertThat(w.oppositeRiderCount()).isEqualTo(3);
            });
    }

    @Test
    @DisplayName("END-87 — amb un cinquè pilot amb empat, l'empat no compta i continua l'avís (3 de 4)")
    void tiedRiderDoesNotCount() {
        caseD(Duration.ofDays(10));
        rider(2, 2, Duration.ofDays(5));

        assertThat(GateDirectionPolicy.review(crossings, NOW, null, SETTINGS)).hasValueSatisfying(w -> assertThat(w.riderCount()).isEqualTo(4));
    }

    @Test
    @DisplayName("END-87 e — 1 pilot amb 20 N→S i 2 amb 2 S→N: no surt (es compta per pilots, no per creuaments)")
    void perRiderNotPerCrossing() {
        rider(0, 20, Duration.ofDays(3));
        rider(2, 0, Duration.ofDays(3));
        rider(2, 0, Duration.ofDays(3));

        assertThat(GateDirectionPolicy.review(crossings, NOW, null, SETTINGS)).isEmpty();
    }

    @Test
    @DisplayName("END-87 f — 3 pilots N→S però només 8 creuaments: no surt")
    void tooFewCrossings() {
        rider(0, 3, Duration.ofDays(3));
        rider(0, 3, Duration.ofDays(3));
        rider(0, 2, Duration.ofDays(3));

        assertThat(GateDirectionPolicy.review(crossings, NOW, null, SETTINGS)).isEmpty();
    }

    @Test
    @DisplayName("END-87 g — com (d) però amb els creuaments de fa 4 mesos: no surt")
    void oldCrossingsDoNotCount() {
        caseD(Duration.ofDays(120));

        assertThat(GateDirectionPolicy.review(crossings, NOW, null, SETTINGS)).isEmpty();
    }

    @Test
    @DisplayName("END-87, D8 — desestimat: no torna a sortir amb els mateixos creuaments, sinó amb 90 dies de nous")
    void dismissal() {
        caseD(Duration.ofDays(10));

        assertThat(GateDirectionPolicy.review(crossings, NOW, NOW.minus(Duration.ofDays(1)), SETTINGS)).isEmpty();
        assertThat(GateDirectionPolicy.review(crossings, NOW.plus(Duration.ofDays(91)), NOW.minus(Duration.ofDays(1)), SETTINGS)).isEmpty();

        List<GateCrossingRecord> fresh = new ArrayList<>(crossings);
        crossings.clear();
        caseD(Duration.ofDays(-60));
        fresh.addAll(crossings);
        assertThat(GateDirectionPolicy.review(fresh, NOW.plus(Duration.ofDays(91)), NOW.minus(Duration.ofDays(1)), SETTINGS)).isPresent();
    }

    @Test
    @DisplayName("END-87 — R88: el 70 % exacte dels pilots (7 de 10) ja fa sortir l'avís")
    void exactlySeventyPercent() {
        for (int i = 0; i < 7; i++) rider(0, 1, Duration.ofDays(2));
        for (int i = 0; i < 3; i++) rider(1, 0, Duration.ofDays(2));

        assertThat(GateDirectionPolicy.review(crossings, NOW, null, SETTINGS))
            .hasValueSatisfying(w -> assertThat(w.oppositeRiderCount()).isEqualTo(7));
    }
}
