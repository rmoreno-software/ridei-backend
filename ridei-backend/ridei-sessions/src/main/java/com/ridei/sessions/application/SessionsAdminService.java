package com.ridei.sessions.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.SessionsAdminUseCase;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateCrossingRecord;
import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.GateFlipDismissal;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SiteVenue.SiteGate;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort.CurrentGate;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.GateFlipDismissalRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.service.GateDirectionPolicy;
import com.ridei.sessions.domain.service.GateDiscardPolicy;

/**
 * C§1.13. Les entrades es calculen en consultar: {@code GATE_DISCARDED} a partir dels descarts
 * (R57) i {@code GATE_TO_FLIP} a partir dels creuaments de la porta actual (R88). La porta actual
 * d'una pista és la del creuament més recent.
 */
public class SessionsAdminService implements SessionsAdminUseCase {

    private final SessionRepositoryPort sessions;
    private final GateDiscardRepositoryPort gateDiscards;
    private final GateCrossingRepositoryPort gateCrossings;
    private final GateFlipDismissalRepositoryPort dismissals;
    private final SiteCatalogPort serviceCatalog;
    private final ProcessingSettings settings;
    private final Clock clock;

    public SessionsAdminService(
        SessionRepositoryPort sessions, GateDiscardRepositoryPort gateDiscards, GateCrossingRepositoryPort gateCrossings,
        GateFlipDismissalRepositoryPort dismissals, SiteCatalogPort serviceCatalog, ProcessingSettings settings, Clock clock
    ) {
        this.sessions = sessions;
        this.gateDiscards = gateDiscards;
        this.gateCrossings = gateCrossings;
        this.dismissals = dismissals;
        this.serviceCatalog = serviceCatalog;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ReviewPage reviewQueue(VenueId venueId, TrackId trackId, int page, int size) {
        if (page < 0 || size < 1) throw new IllegalArgumentException("Invalid page");
        Instant now = clock.instant();
        List<ReviewItem> items = new ArrayList<>();
        for (TrackId track : gateDiscards.tracksWithNotTheStartDiscards()) {
            if (trackId != null && !trackId.equals(track)) continue;
            discardedItems(track, venueId, items);
        }
        for (CurrentGate gate : gateCrossings.currentGates(now.minus(window()))) {
            if (trackId != null && !trackId.equals(gate.trackId())) continue;
            flipItem(gate, venueId, now).ifPresent(items::add);
        }
        items.sort(Comparator.comparing(ReviewItem::since));
        int totalPages = (int) Math.ceil(items.size() / (double) size);
        int from = (int) Math.min((long) page * size, items.size());
        int to = Math.min(from + size, items.size());
        return new ReviewPage(List.copyOf(items.subList(from, to)), page, size, items.size(), totalPages);
    }

    @Override
    @Transactional
    public void dismissGateFlipWarning(TrackId trackId) {
        Instant now = clock.instant();
        for (CurrentGate gate : gateCrossings.currentGates(now.minus(window()))) {
            if (!gate.trackId().equals(trackId) || warning(gate, now).isEmpty()) continue;
            dismissals.save(new GateFlipDismissal(trackId, gate.gateId(), now));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public GateImpact gateImpact(TrackId trackId) {
        int laps = 0;
        Set<RiderId> riders = new HashSet<>();
        for (Session session : sessions.findByTrack(trackId)) {
            if (session.timingModel() != TimingModel.NETWORK || session.timing().laps().isEmpty()) continue;
            laps += session.timing().laps().size();
            riders.add(session.riderId());
        }
        return new GateImpact(laps, riders.size(), 0);
    }

    /** {@code GATE_DISCARDED} (R57): amaga la pista si ja té porta o si se n'han desactivat les propostes. */
    private void discardedItems(TrackId track, VenueId venueFilter, List<ReviewItem> into) {
        Session latest = latestSession(track).orElse(null);
        if (latest == null || !matches(latest, venueFilter)) return;
        TrackContext context = sessions.findByTrack(track).stream().map(s -> s.processing().trackContext()).filter(c -> c != null)
            .reduce((a, b) -> b).orElse(null);
        if (context != null && (context.hasGate() || context.gateProposalsDisabled())) return;
        List<GateDiscard> discards = gateDiscards.findByTrack(track, Instant.EPOCH);
        for (GateDiscard representative : GateDiscardPolicy.discardedForEveryone(discards, settings)) {
            GateDiscardPolicy.Zone zone = GateDiscardPolicy.zone(discards, representative, settings);
            into.add(new ReviewItem(ReviewKind.GATE_DISCARDED, latest.association().venue().id(), latest.association().venue().name(),
                track, latest.association().track().name(), zone.since(), Gate.of(representative.left(), representative.right()),
                zone.riderCount(), null, null));
        }
    }

    /** {@code GATE_TO_FLIP} (R88), calculat ara. La línia la dona circuits. */
    private Optional<ReviewItem> flipItem(CurrentGate gate, VenueId venueFilter, Instant now) {
        Session latest = latestSession(gate.trackId()).orElse(null);
        if (latest == null || !matches(latest, venueFilter)) return Optional.empty();
        Optional<GateDirectionPolicy.FlipWarning> warning = warning(gate, now);
        if (warning.isEmpty()) return Optional.empty();
        VenueId venue = latest.association().venue().id();
        Optional<Gate> line = serviceCatalog.findSite(venue).flatMap(v -> v.track(gate.trackId()))
            .map(SiteTrack::gate).filter(g -> g != null && g.id().equals(gate.gateId())).map(SiteGate::line);
        if (line.isEmpty()) return Optional.empty();
        Instant dismissedAt = dismissedAt(gate);
        Instant since = gateCrossings.findByGate(gate.trackId(), gate.gateId(), now.minus(window())).stream()
            .map(GateCrossingRecord::crossedAt).filter(t -> dismissedAt == null || t.isAfter(dismissedAt)).min(Comparator.naturalOrder())
            .orElse(now);
        GateDirectionPolicy.FlipWarning w = warning.get();
        return Optional.of(new ReviewItem(ReviewKind.GATE_TO_FLIP, venue, latest.association().venue().name(), gate.trackId(),
            latest.association().track().name(), since, line.get(), w.riderCount(), w.oppositeRiderCount(), w.crossingCount()));
    }

    private Optional<GateDirectionPolicy.FlipWarning> warning(CurrentGate gate, Instant now) {
        List<GateCrossingRecord> crossings = gateCrossings.findByGate(gate.trackId(), gate.gateId(), now.minus(window()));
        return GateDirectionPolicy.review(crossings, now, dismissedAt(gate), settings);
    }

    private Instant dismissedAt(CurrentGate gate) {
        return dismissals.find(gate.trackId(), gate.gateId()).map(GateFlipDismissal::dismissedAt).orElse(null);
    }

    /** Els noms surten de les sessions de la pista, no de circuits (C§1.13). */
    private Optional<Session> latestSession(TrackId track) {
        List<Session> onTrack = sessions.findByTrack(track);
        return onTrack.isEmpty() ? Optional.empty() : Optional.of(onTrack.get(onTrack.size() - 1));
    }

    private static boolean matches(Session session, VenueId venueFilter) {
        return session.association().venue() != null && (venueFilter == null || venueFilter.equals(session.association().venue().id()));
    }

    private Duration window() {
        return Duration.ofDays(settings.gateFlipWindowDays());
    }
}
