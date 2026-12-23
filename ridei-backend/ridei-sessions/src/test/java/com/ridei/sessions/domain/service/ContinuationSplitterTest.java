package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.service.ContinuationSplitter.Piece;

class ContinuationSplitterTest {

    private static final long HOUR = 3_600_000L;
    private static final long SIX_HOURS = 6 * HOUR;
    private static final long T0 = MoiaFixture.START.toEpochMilli();

    private static List<TelemetrySample> everySecond(long fromMillis, long toMillis) {
        List<TelemetrySample> samples = new ArrayList<>();
        for (long t = fromMillis; t <= toMillis; t += 1000) {
            samples.add(new TelemetrySample(t, MoiaFixture.at(0, 0), 5.0, 8.0, null));
        }
        return samples;
    }

    @Test
    @DisplayName("END-59 — 7 h seguides: dues sessions de continuació, de 6 h i d'1 h, sense perdre cap mostra")
    void splitsAtSixHours() {
        List<TelemetrySample> samples = everySecond(T0, T0 + 7 * HOUR);

        List<Piece> pieces = ContinuationSplitter.split(samples, List.of(), SIX_HOURS);

        assertThat(pieces).hasSize(2);
        assertThat(pieces.get(0).samples().get(pieces.get(0).samples().size() - 1).timeMillis()).isLessThan(T0 + SIX_HOURS);
        assertThat(pieces.get(1).samples().get(0).timeMillis()).isEqualTo(T0 + SIX_HOURS);
        assertThat(pieces.get(0).samples().size() + pieces.get(1).samples().size()).isEqualTo(samples.size());
    }

    @Test
    @DisplayName("R63 — fins a 6 h, una sola sessió")
    void shortSessionIsNotSplit() {
        List<TelemetrySample> samples = everySecond(T0, T0 + SIX_HOURS);

        assertThat(ContinuationSplitter.split(samples, List.of(), SIX_HOURS)).singleElement()
            .satisfies(p -> assertThat(p.samples()).hasSize(samples.size()));
    }

    @Test
    @DisplayName("R63 — si el tall cau dins d'una pausa, la sessió es tanca a l'inici de la pausa i la següent comença en acabar-la")
    void cutInsideAPause() {
        Pause pause = new Pause(Instant.ofEpochMilli(T0 + 5 * HOUR + 30 * 60_000), Instant.ofEpochMilli(T0 + 6 * HOUR + 30 * 60_000));
        List<TelemetrySample> samples = new ArrayList<>(everySecond(T0, pause.from().toEpochMilli()));
        samples.addAll(everySecond(pause.to().toEpochMilli(), T0 + 8 * HOUR));

        List<Piece> pieces = ContinuationSplitter.split(samples, List.of(pause), SIX_HOURS);

        assertThat(pieces).hasSize(2);
        assertThat(pieces.get(0).samples().get(pieces.get(0).samples().size() - 1).timeMillis()).isEqualTo(pause.from().toEpochMilli());
        assertThat(pieces.get(1).samples().get(0).timeMillis()).isEqualTo(pause.to().toEpochMilli());
        assertThat(pieces.get(0).pauses()).isEmpty();
        assertThat(pieces.get(1).pauses()).isEmpty();
        assertThat(pieces.get(0).samples().size() + pieces.get(1).samples().size()).isEqualTo(samples.size());
    }
}
