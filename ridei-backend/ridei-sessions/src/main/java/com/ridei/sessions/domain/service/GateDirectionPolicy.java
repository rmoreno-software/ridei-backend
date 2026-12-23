package com.ridei.sessions.domain.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;

/**
 * Sentit d'una porta (R88, D8).
 *
 * <ul>
 *   <li>Per marcar: el sentit majoritari dels creuaments del pilot en totes les seves sessions de
 *       la pista. Amb menys de 2 creuaments o empat, no n'hi ha i el tria el pilot.</li>
 *   <li>Avís de girar ({@code GATE_TO_FLIP}): es mesura per pilots, amb els creuaments de la
 *       finestra. Cada pilot hi aporta el seu sentit majoritari; un pilot amb empat no compta. Surt
 *       si almenys {@code gateFlipShare} dels pilots hi passen en sentit contrari, amb un mínim de
 *       {@code gateFlipMinRiders} pilots i {@code gateFlipMinCrossings} creuaments.</li>
 *   <li>Desestimat (D8): mentre {@code now − dismissedAt} és més curt que la finestra no surt;
 *       després només compten els creuaments posteriors a la desestimació.</li>
 * </ul>
 */
public final class GateDirectionPolicy {

    private static final int MIN_CROSSINGS_TO_DECIDE = 2;

    private GateDirectionPolicy() {}

    /** Sentit majoritari per marcar la porta; buit amb menys de 2 creuaments o empat. */
    public static Optional<LapDirection> majority(List<LapDirection> directions) {
        if (directions.size() < MIN_CROSSINGS_TO_DECIDE) return Optional.empty();
        return strictMajority(directions);
    }

    /** @param riderCount pilots que compten (sense empats) · @param oppositeRiderCount els que hi passen al revés */
    public record FlipWarning(int riderCount, int oppositeRiderCount, int crossingCount) {}

    public static Optional<FlipWarning> review(List<GateCrossingRecord> crossings, Instant now, Instant dismissedAt, ProcessingSettings settings) {
        Duration window = Duration.ofDays(settings.gateFlipWindowDays());
        if (dismissedAt != null && Duration.between(dismissedAt, now).compareTo(window) < 0) return Optional.empty();
        Instant from = now.minus(window);
        List<GateCrossingRecord> recent = crossings.stream()
            .filter(c -> !c.crossedAt().isBefore(from) && !c.crossedAt().isAfter(now))
            .filter(c -> dismissedAt == null || c.crossedAt().isAfter(dismissedAt))
            .toList();
        if (recent.size() < settings.gateFlipMinCrossings()) return Optional.empty();
        Map<RiderId, List<LapDirection>> byRider = recent.stream()
            .collect(Collectors.groupingBy(GateCrossingRecord::riderId, Collectors.mapping(GateCrossingRecord::direction, Collectors.toList())));
        int riders = 0;
        int opposite = 0;
        for (List<LapDirection> directions : byRider.values()) {
            Optional<LapDirection> majority = strictMajority(directions);
            if (majority.isEmpty()) continue;
            riders++;
            if (majority.get() == LapDirection.REVERSE) opposite++;
        }
        if (riders < settings.gateFlipMinRiders() || !reachesShare(opposite, riders, settings.gateFlipShare())) return Optional.empty();
        return Optional.of(new FlipWarning(riders, opposite, recent.size()));
    }

    /** En percentatge enter, perquè el 70 % exacte compti sense errors de coma flotant. */
    private static boolean reachesShare(int part, int total, double share) {
        return part * 100L >= Math.round(share * 100) * (long) total;
    }

    private static Optional<LapDirection> strictMajority(List<LapDirection> directions) {
        long gate = directions.stream().filter(d -> d == LapDirection.GATE).count();
        long reverse = directions.size() - gate;
        if (gate == reverse) return Optional.empty();
        return Optional.of(gate > reverse ? LapDirection.GATE : LapDirection.REVERSE);
    }
}
