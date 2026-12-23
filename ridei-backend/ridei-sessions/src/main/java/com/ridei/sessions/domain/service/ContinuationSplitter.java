package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.List;

import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Parteix una gravació en sessions de continuació d'un màxim de {@code limitMillis} (6 h ⚙) des
 * de la primera mostra (R63, pla §0.9). Si un tall cau dins d'una pausa, el tros es tanca a
 * l'inici de la pausa i el següent comença en acabar-la: la pausa no és de cap dels dos. Cap mostra
 * no es perd.
 */
public final class ContinuationSplitter {

    private ContinuationSplitter() {}

    public record Piece(List<TelemetrySample> samples, List<Pause> pauses) {}

    public static List<Piece> split(List<TelemetrySample> samples, List<Pause> pauses, long limitMillis) {
        if (samples.isEmpty()) return List.of(new Piece(List.of(), pauses));
        List<long[]> bounds = new ArrayList<>(); // [from, to) en temps
        List<Pause> dropped = new ArrayList<>();
        long from = samples.get(0).timeMillis();
        long last = samples.get(samples.size() - 1).timeMillis();
        long cut = from + limitMillis;
        while (cut < last) {
            final long at = cut;
            Pause straddling = pauses.stream()
                .filter(p -> p.from().toEpochMilli() < at && p.to().toEpochMilli() > at).findFirst().orElse(null);
            if (straddling != null) {
                bounds.add(new long[] {from, straddling.from().toEpochMilli() + 1});
                dropped.add(straddling);
                from = straddling.to().toEpochMilli();
            } else {
                bounds.add(new long[] {from, at});
                from = at;
            }
            cut = from + limitMillis;
        }
        bounds.add(new long[] {from, Long.MAX_VALUE});

        List<Piece> pieces = new ArrayList<>();
        for (long[] b : bounds) {
            List<TelemetrySample> piece = samples.stream().filter(s -> s.timeMillis() >= b[0] && s.timeMillis() < b[1]).toList();
            List<Pause> own = pauses.stream()
                .filter(p -> !dropped.contains(p) && p.from().toEpochMilli() >= b[0] && p.from().toEpochMilli() < b[1]).toList();
            if (!piece.isEmpty()) pieces.add(new Piece(piece, own));
        }
        return List.copyOf(pieces);
    }
}
