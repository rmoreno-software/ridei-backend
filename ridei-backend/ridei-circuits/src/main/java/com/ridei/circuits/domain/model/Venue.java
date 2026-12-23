package com.ridei.circuits.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.ridei.circuits.domain.event.DomainEvent;
import com.ridei.circuits.domain.event.GateArchived;
import com.ridei.circuits.domain.event.GateCreated;
import com.ridei.circuits.domain.event.GateDeleted;
import com.ridei.circuits.domain.event.GateFlipped;
import com.ridei.circuits.domain.event.GateMoved;
import com.ridei.circuits.domain.event.GateProposalsChanged;
import com.ridei.circuits.domain.event.GateRestored;
import com.ridei.circuits.domain.event.GateVerified;
import com.ridei.circuits.domain.event.LayoutGeometryChanged;
import com.ridei.circuits.domain.event.PaddockChanged;
import com.ridei.circuits.domain.event.PerimeterChanged;
import com.ridei.circuits.domain.event.TrackAreaChanged;
import com.ridei.circuits.domain.event.TrackDisciplineChanged;
import com.ridei.circuits.domain.event.LayoutAdded;
import com.ridei.circuits.domain.event.LayoutMerged;
import com.ridei.circuits.domain.event.TrackAdded;
import com.ridei.circuits.domain.event.TrackMerged;
import com.ridei.circuits.domain.event.VenueMerged;
import com.ridei.circuits.domain.event.VenueProposed;
import com.ridei.circuits.domain.exception.DuplicateTrackException;
import com.ridei.circuits.domain.exception.GateAlreadyExistsException;
import com.ridei.circuits.domain.exception.MergeNotSupportedForTrailNetworkException;
import com.ridei.circuits.domain.exception.NotRestorableException;
import com.ridei.circuits.domain.exception.OutsidePerimeterException;
import com.ridei.circuits.domain.exception.PaddockArchiveNotConfirmedException;
import com.ridei.circuits.domain.exception.PerimeterRequiredException;
import com.ridei.circuits.domain.exception.InvalidMergeException;
import com.ridei.circuits.domain.exception.LayoutNotFoundException;
import com.ridei.circuits.domain.exception.MergedCatalogItemException;
import com.ridei.circuits.domain.exception.TrackNotFoundException;

/**
 * Raíz del agregado: un complejo (dónde está). Contiene sus {@link Track}s y, a través de
 * ellos, sus {@link Layout}s. Toda mutación pasa por aquí, actualiza {@code updatedAt} (lo
 * que hace subir la versión optimista) y registra los eventos de dominio correspondientes.
 */
public final class Venue {

    private final VenueId id;
    private VenueName name;
    private CountryCode countryCode;
    private GeoPoint location;
    private ExternalPlaceId externalPlaceId;
    private CatalogStatus status;
    private VenueId mergedInto;
    private final UserId createdBy;
    private final Instant createdAt;
    private Instant updatedAt;
    private final Long version;
    private final List<Track> tracks;
    /** Perímetre (R4): {@code null} = pendent. */
    private GeoPolygon perimeter;
    /** Paddock (R5): com a molt un d'actiu; els arxivats (R85) es conserven. */
    private final List<SitePolygon> paddocks;
    private final List<DomainEvent> domainEvents = new ArrayList<>();

    private Venue(
        VenueId id,
        VenueName name,
        CountryCode countryCode,
        GeoPoint location,
        ExternalPlaceId externalPlaceId,
        CatalogStatus status,
        VenueId mergedInto,
        UserId createdBy,
        Instant createdAt,
        Instant updatedAt,
        Long version,
        List<Track> tracks,
        GeoPolygon perimeter,
        List<SitePolygon> paddocks
    ) {
        this.perimeter = perimeter;
        this.paddocks = paddocks;
        this.id = id;
        this.name = name;
        this.countryCode = countryCode;
        this.location = location;
        this.externalPlaceId = externalPlaceId;
        this.status = status;
        this.mergedInto = mergedInto;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
        this.tracks = tracks;
    }

    /**
     * Un usuario propone un venue con su primer track y, opcionalmente, su primer layout
     * (que pasa a ser el default). Entra como {@code PENDING_REVIEW}.
     */
    public static Venue propose(
        VenueName name,
        CountryCode countryCode,
        GeoPoint location,
        ExternalPlaceId externalPlaceId,
        UserId proposedBy,
        TrackSpec firstTrack,
        LayoutSpec firstLayout,
        Instant now
    ) {
        if (name == null || countryCode == null || location == null) {
            throw new IllegalArgumentException("Venue name, country and location are required");
        }
        if (proposedBy == null) throw new IllegalArgumentException("Proposer is required");
        if (firstTrack == null) throw new IllegalArgumentException("A venue needs its first track");

        Venue venue = new Venue(
            VenueId.newId(), name, countryCode, location, externalPlaceId,
            CatalogStatus.PENDING_REVIEW, null, proposedBy, now, now, null, new ArrayList<>(),
            null, new ArrayList<>()
        );
        venue.record(new VenueProposed(venue.id, name, countryCode, location, proposedBy, now));
        // C§1.1: una pista ENDURO proposada amb traçat és un circuit tancat; sense, una xarxa.
        Track track = venue.addTrack(firstTrack, TrackType.forNewTrack(firstTrack.discipline(), firstLayout != null), now);
        if (firstLayout != null) venue.addLayout(track.getId(), firstLayout, now);
        return venue;
    }

    public static Venue reconstitute(
        VenueId id,
        VenueName name,
        CountryCode countryCode,
        GeoPoint location,
        ExternalPlaceId externalPlaceId,
        CatalogStatus status,
        VenueId mergedInto,
        UserId createdBy,
        Instant createdAt,
        Instant updatedAt,
        Long version,
        List<Track> tracks
    ) {
        return reconstitute(id, name, countryCode, location, externalPlaceId, status, mergedInto, createdBy,
            createdAt, updatedAt, version, tracks, null, List.of());
    }

    public static Venue reconstitute(
        VenueId id,
        VenueName name,
        CountryCode countryCode,
        GeoPoint location,
        ExternalPlaceId externalPlaceId,
        CatalogStatus status,
        VenueId mergedInto,
        UserId createdBy,
        Instant createdAt,
        Instant updatedAt,
        Long version,
        List<Track> tracks,
        GeoPolygon perimeter,
        List<SitePolygon> paddocks
    ) {
        if (paddocks != null && paddocks.stream().filter(SitePolygon::isActive).count() > 1) {
            throw new IllegalArgumentException("Venue " + id + " has more than one active paddock");
        }
        if (id == null || name == null || countryCode == null || location == null || status == null
            || createdAt == null || updatedAt == null) {
            throw new IllegalArgumentException("Venue id, name, country, location, status and dates are required");
        }
        return new Venue(id, name, countryCode, location, externalPlaceId, status, mergedInto, createdBy,
            createdAt, updatedAt, version, new ArrayList<>(tracks == null ? List.of() : tracks),
            perimeter, new ArrayList<>(paddocks == null ? List.of() : paddocks));
    }

    // ── Tracks y layouts ────────────────────────────────────────────────────────────────

    /**
     * Rechaza un track de la misma disciplina y nombre similar ({@link DuplicateTrackException}).
     * El tipo lo decide el catálogo (C§1.1): {@code ENDURO} → {@code TRAIL_NETWORK}; el resto,
     * circuito cerrado.
     */
    public Track addTrack(TrackSpec spec, Instant now) {
        return addTrack(spec, TrackType.forNewTrack(spec.discipline(), false), now);
    }

    private Track addTrack(TrackSpec spec, TrackType type, Instant now) {
        requireActive();
        rejectDuplicateTrack(spec, null);
        Track track = Track.create(spec, type, now);
        tracks.add(track);
        touch(now);
        record(new TrackAdded(id, track.getId(), spec.discipline(), spec.name(), now));
        return track;
    }

    public Layout addLayout(TrackId trackId, LayoutSpec spec, Instant now) {
        requireActive();
        Layout layout = track(trackId).addLayout(spec, now);
        touch(now);
        record(new LayoutAdded(id, trackId, layout.getId(), layout.getName(), layout.isDefault(), now));
        return layout;
    }

    public void setDefaultLayout(TrackId trackId, LayoutId layoutId, Instant now) {
        requireActive();
        track(trackId).setDefaultLayout(layoutId);
        touch(now);
    }

    // ── Verificación y correcciones (admin) ─────────────────────────────────────────────

    public void verify(Instant now) {
        requireActive();
        status = CatalogStatus.VERIFIED;
        touch(now);
    }

    public void verifyTrack(TrackId trackId, Instant now) {
        track(trackId).verify();
        touch(now);
    }

    public void verifyLayout(LayoutId layoutId, Instant now) {
        trackOfLayout(layoutId).verifyLayout(layoutId);
        touch(now);
    }

    public void correct(VenueCorrection correction, Instant now) {
        requireActive();
        if (correction.name() != null) name = correction.name();
        if (correction.countryCode() != null) countryCode = correction.countryCode();
        if (correction.location() != null) location = correction.location();
        if (correction.externalPlaceId() != null) externalPlaceId = correction.externalPlaceId();
        touch(now);
    }

    public void correctTrack(TrackId trackId, TrackCorrection correction, Instant now) {
        Track track = track(trackId);
        track.requireActive();
        TrackSpec corrected = correction.applyTo(track.spec());
        rejectDuplicateTrack(corrected, trackId);
        boolean disciplineChanged = corrected.discipline() != track.getDiscipline();
        track.correct(corrected);
        touch(now);
        // I12: el tipus no canvia; sessions reprocessa amb el model i el perfil nous (R54).
        if (disciplineChanged) record(new TrackDisciplineChanged(id, trackId, now));
    }

    public void correctLayout(LayoutId layoutId, LayoutCorrection correction, Instant now) {
        Track track = trackOfLayout(layoutId);
        Layout layout = track.layout(layoutId);
        LayoutPath pathBefore = layout.getPath();
        FinishLine finishLineBefore = layout.getFinishLine();
        track.correctLayout(layoutId, correction);
        touch(now);
        // R93: meta o dibuix nous → sessions reprocessa les sessions del traçat.
        if (!Objects.equals(pathBefore, layout.getPath()) || !Objects.equals(finishLineBefore, layout.getFinishLine())) {
            record(new LayoutGeometryChanged(id, track.getId(), layoutId, now));
        }
    }

    // ── Fusiones (admin) ────────────────────────────────────────────────────────────────

    /**
     * Este venue es un duplicado de {@code target}: todos sus tracks pasan a {@code target}
     * conservando sus ids. Los que chocan con un track existente (misma disciplina y nombre
     * similar) se fusionan con él, junto con sus layouts.
     */
    public void mergeInto(Venue target, Instant now) {
        requireActive();
        target.requireActive();
        if (target.id.equals(id)) throw new InvalidMergeException("A venue cannot be merged into itself");
        // END-101 (R83): a F1 no es fusionen recintes amb perímetre o paddock, ni amb pistes TRAIL_NETWORK.
        if (hasSite() || target.hasSite() || hasTrailNetwork() || target.hasTrailNetwork()) {
            throw new MergeNotSupportedForTrailNetworkException(
                "Venues with a perimeter, a paddock or trail-network tracks cannot be merged yet");
        }

        List<TrackId> moved = new ArrayList<>();
        for (Track track : List.copyOf(tracks)) {
            if (track.isActive()) {
                target.findDuplicateTrack(track.spec(), null)
                    .ifPresent(existing -> recordAbsorption(existing.absorb(track), track, existing, target, now));
            }
            tracks.remove(track);
            target.tracks.add(track);
            moved.add(track.getId());
        }
        status = CatalogStatus.MERGED;
        mergedInto = target.id;
        touch(now);
        target.touch(now);
        record(new VenueMerged(id, target.id, moved, now));
    }

    /**
     * El track {@code sourceTrackId} de este venue es un duplicado de {@code targetTrackId}
     * (de este u otro venue). Queda {@code MERGED} aquí y sus layouts se incorporan al destino.
     */
    public void mergeTrackInto(TrackId sourceTrackId, Venue targetVenue, TrackId targetTrackId, Instant now) {
        if (targetVenue != this && targetVenue.id.equals(id)) {
            throw new IllegalArgumentException("Pass the same Venue instance when merging tracks of one venue");
        }
        requireActive();
        targetVenue.requireActive();
        Track source = track(sourceTrackId);
        Track target = targetVenue.track(targetTrackId);
        // END-101 a (R83): les pistes TRAIL_NETWORK no es fusionen a F1.
        if (source.isTrailNetwork() || target.isTrailNetwork()) {
            throw new MergeNotSupportedForTrailNetworkException("Trail-network tracks cannot be merged yet");
        }
        recordAbsorption(target.absorb(source), source, target, targetVenue, now);
        touch(now);
        targetVenue.touch(now);
    }

    /** Fusiona dos layouts de un mismo track. */
    public void mergeLayouts(LayoutId sourceId, LayoutId targetId, Instant now) {
        requireActive();
        Track track = trackOfLayout(sourceId);
        if (!track.hasLayout(targetId)) throw new InvalidMergeException("Only layouts of the same track can be merged");
        track.mergeLayouts(sourceId, targetId);
        touch(now);
        record(new LayoutMerged(sourceId, targetId, track.getId(), now, id, track.getId(), id));
    }

    private void recordAbsorption(TrackAbsorption absorption, Track source, Track target, Venue targetVenue, Instant now) {
        record(new TrackMerged(source.getId(), target.getId(), targetVenue.id, absorption.movedLayouts(), now, id));
        absorption.mergedLayouts().forEach(merged ->
            record(new LayoutMerged(merged.source(), merged.target(), target.getId(), now, id, source.getId(), targetVenue.id)));
    }

    // ── Perímetre, paddock, àrees i porta (admin, C§1.2) ────────────────────────────────

    /** Impacte de {@code polygon} com a perímetre nou, sense canviar res (R85, C§1.2 preview). */
    public PerimeterImpact previewPerimeter(GeoPolygon polygon) {
        requireActive();
        List<PerimeterImpact.Affected> affected = new ArrayList<>();
        boolean paddockOut = false;
        Optional<SitePolygon> currentPaddock = paddock();
        if (currentPaddock.isPresent()) {
            GeoPolygon.ClipResult clip = currentPaddock.get().getPolygon().clipTo(polygon);
            if (clip.kind() != GeoPolygon.ClipResult.Kind.INSIDE) {
                paddockOut = clip.kind() == GeoPolygon.ClipResult.Kind.OUTSIDE;
                affected.add(new PerimeterImpact.Affected(PerimeterImpact.Kind.PADDOCK, currentPaddock.get().getId(), null, effectOf(clip)));
            }
        }
        for (Track track : activeTracks()) {
            track.area().ifPresent(area -> {
                GeoPolygon.ClipResult clip = area.getPolygon().clipTo(polygon);
                if (clip.kind() != GeoPolygon.ClipResult.Kind.INSIDE) {
                    affected.add(new PerimeterImpact.Affected(PerimeterImpact.Kind.TRACK_AREA, area.getId(), track.getId(), effectOf(clip)));
                }
            });
            track.gate().filter(gate -> !gate.getLine().isInside(polygon)).ifPresent(gate ->
                affected.add(new PerimeterImpact.Affected(PerimeterImpact.Kind.GATE, gate.getId(), track.getId(), PerimeterImpact.Effect.ARCHIVED)));
        }
        return new PerimeterImpact(affected, restorable(polygon, affected), paddockOut);
    }

    /**
     * Dibuixa o canvia el perímetre (R4, R85, C§1.2). Retalla o arxiva el que en queda fora i
     * recupera els elements de {@code restore}. Si alguna validació falla, no canvia res.
     */
    public void setPerimeter(GeoPolygon polygon, boolean confirmPaddockArchive, List<PerimeterImpact.RestoreRef> restore, Instant now) {
        requireActive();
        if (polygon == null) throw new IllegalArgumentException("The perimeter polygon is required");
        PerimeterImpact impact = previewPerimeter(polygon);
        if (impact.paddockArchiveNeedsConfirmation() && !confirmPaddockArchive) throw new PaddockArchiveNotConfirmedException();

        List<Runnable> restores = new ArrayList<>();
        for (PerimeterImpact.RestoreRef ref : restore == null ? List.<PerimeterImpact.RestoreRef>of() : restore) {
            if (isActiveElement(ref)) continue; // C§1.2: repetir la crida dona el mateix resultat.
            PerimeterImpact.Restorable item = impact.restorable().stream()
                .filter(r -> r.kind() == ref.kind() && r.id().equals(ref.id()))
                .findFirst()
                .orElseThrow(() -> new NotRestorableException(ref.kind() + " " + ref.id() + " cannot be restored with this perimeter"));
            restores.add(() -> restoreElement(item, now));
        }
        // Una porta recuperada en una pista que ja en tindrà una altra: 409 abans de canviar res (R6).
        for (PerimeterImpact.RestoreRef ref : restore == null ? List.<PerimeterImpact.RestoreRef>of() : restore) {
            if (ref.kind() == PerimeterImpact.Kind.GATE && !isActiveElement(ref)) {
                Track track = trackOfGate(ref.id());
                boolean keepsAnActiveGate = track.gate().filter(gate -> gate.getLine().isInside(polygon)).isPresent();
                if (keepsAnActiveGate) throw new GateAlreadyExistsException();
            }
        }

        boolean perimeterChanged = !polygon.equals(perimeter);
        perimeter = polygon;
        for (PerimeterImpact.Affected item : impact.affected()) applyEffect(item, polygon, now);
        restores.forEach(Runnable::run);
        if (perimeterChanged) {
            touch(now);
            record(new PerimeterChanged(id, now));
        } else if (!impact.affected().isEmpty() || !restores.isEmpty()) {
            touch(now);
        }
    }

    /** Paddock (R5): dins del perímetre. Conserva l'id si ja n'hi havia un d'actiu. */
    public void setPaddock(GeoPolygon polygon, Instant now) {
        requireActive();
        requireInsidePerimeter(polygon, "The paddock");
        Optional<SitePolygon> current = paddock();
        if (current.isPresent()) {
            if (current.get().getPolygon().equals(polygon)) return;
            current.get().reshape(polygon);
        } else {
            paddocks.add(SitePolygon.create(polygon));
        }
        touch(now);
        record(new PaddockChanged(id, now));
    }

    /** Esborra el paddock actiu; sense paddock no fa res (C§1.2). */
    public void removePaddock(Instant now) {
        requireActive();
        Optional<SitePolygon> current = paddock();
        if (current.isEmpty()) return;
        paddocks.remove(current.get());
        touch(now);
        record(new PaddockChanged(id, now));
    }

    /** Àrea d'una pista (R56): dins del perímetre. Qualsevol tipus de pista. */
    public void setTrackArea(TrackId trackId, GeoPolygon polygon, Instant now) {
        requireActive();
        Track track = track(trackId);
        requireInsidePerimeter(polygon, "The track area");
        if (track.setArea(polygon)) {
            touch(now);
            record(new TrackAreaChanged(id, trackId, now));
        }
    }

    public void removeTrackArea(TrackId trackId, Instant now) {
        requireActive();
        if (track(trackId).removeArea()) {
            touch(now);
            record(new TrackAreaChanged(id, trackId, now));
        }
    }

    /** Crea o mou la porta (administrador, R59, C§1.2): queda VERIFIED. */
    public TrackGate placeGate(TrackId trackId, GateLine line, Instant now) {
        requireActive();
        Track track = track(trackId);
        track.requireTrailNetwork();
        requireGateInsidePerimeter(line);
        Optional<TrackGate> before = track.gate();
        GateLine lineBefore = before.map(TrackGate::getLine).orElse(null);
        GateStatus statusBefore = before.map(TrackGate::getStatus).orElse(null);
        boolean proposalsWereDisabled = track.isGateProposalsDisabled();
        TrackGate gate = track.placeGate(line, now);
        boolean changed = before.isEmpty() || !line.equals(lineBefore) || statusBefore != GateStatus.VERIFIED || proposalsWereDisabled;
        if (!changed) return gate;
        touch(now);
        if (before.isEmpty()) {
            record(new GateCreated(id, trackId, gate.getId(), now));
        } else if (!line.equals(lineBefore)) {
            record(new GateMoved(id, trackId, gate.getId(), now));
        } else if (statusBefore != GateStatus.VERIFIED) {
            record(new GateVerified(id, trackId, gate.getId(), now));
        }
        if (proposalsWereDisabled) record(new GateProposalsChanged(id, trackId, false, now));
        return gate;
    }

    /** Porta d'un pilot (C§1.6): pendent (R8). */
    public TrackGate createRiderGate(TrackId trackId, GateLine line, Instant now) {
        requireActive();
        Track track = track(trackId);
        track.requireTrailNetwork();
        requireGateInsidePerimeter(line);
        TrackGate gate = track.createRiderGate(line, now);
        touch(now);
        record(new GateCreated(id, trackId, gate.getId(), now));
        return gate;
    }

    /** {@code PENDING_REVIEW} → {@code VERIFIED}; no reprocessa res (R10). Idempotent. */
    public void verifyGate(TrackId trackId, Instant now) {
        requireActive();
        TrackGate gate = track(trackId).requireGate();
        if (gate.getStatus() == GateStatus.VERIFIED) return;
        gate.verify();
        touch(now);
        record(new GateVerified(id, trackId, gate.getId(), now));
    }

    /** Gira la porta (R59, R88): queda VERIFIED. No és idempotent. */
    public void flipGate(TrackId trackId, Instant now) {
        requireActive();
        TrackGate gate = track(trackId).requireGate();
        gate.flip();
        touch(now);
        record(new GateFlipped(id, trackId, gate.getId(), now));
    }

    /** Esborra la porta (R60); amb {@code disableProposals}, "No proposar-ne cap més". */
    public void deleteGate(TrackId trackId, boolean disableProposals, Instant now) {
        requireActive();
        Track track = track(trackId);
        TrackGate gate = track.deleteGate();
        touch(now);
        record(new GateDeleted(id, trackId, gate.getId(), now));
        if (disableProposals && track.setGateProposalsDisabled(true)) {
            record(new GateProposalsChanged(id, trackId, true, now));
        }
    }

    /** Activa o desactiva les propostes de porta (C§1.2 gate-proposals). Idempotent. */
    public void setGateProposalsDisabled(TrackId trackId, boolean disabled, Instant now) {
        requireActive();
        if (track(trackId).setGateProposalsDisabled(disabled)) {
            touch(now);
            record(new GateProposalsChanged(id, trackId, disabled, now));
        }
    }

    /** El perímetre és necessari si el recinte té alguna pista TRAIL_NETWORK (R4). */
    public boolean perimeterRequired() {
        return hasTrailNetwork();
    }

    private boolean hasTrailNetwork() {
        return activeTracks().stream().anyMatch(Track::isTrailNetwork);
    }

    private boolean hasSite() {
        return perimeter != null || paddock().isPresent();
    }

    private void requireInsidePerimeter(GeoPolygon polygon, String what) {
        if (perimeter == null) throw new PerimeterRequiredException();
        if (!perimeter.contains(polygon)) throw new OutsidePerimeterException(what + " must be inside the venue perimeter");
    }

    private void requireGateInsidePerimeter(GateLine line) {
        if (perimeter != null && !line.isInside(perimeter)) {
            throw new OutsidePerimeterException("The gate must be inside the venue perimeter");
        }
    }

    private static PerimeterImpact.Effect effectOf(GeoPolygon.ClipResult clip) {
        return clip.kind() == GeoPolygon.ClipResult.Kind.OUTSIDE ? PerimeterImpact.Effect.ARCHIVED : PerimeterImpact.Effect.CLIPPED;
    }

    /**
     * Elements arxivats que, amb {@code polygon}, tornen a quedar sencers dins (R85). Un paddock o
     * una àrea arxivats no es poden recuperar si n'hi continuarà havent un d'actiu (com la porta,
     * R6); una porta sí que surt, i recuperar-la amb una altra activa dona 409 (C§1.2).
     */
    private List<PerimeterImpact.Restorable> restorable(GeoPolygon polygon, List<PerimeterImpact.Affected> affected) {
        List<PerimeterImpact.Restorable> result = new ArrayList<>();
        boolean paddockStaysActive = paddock().isPresent() && affected.stream()
            .noneMatch(a -> a.kind() == PerimeterImpact.Kind.PADDOCK && a.effect() == PerimeterImpact.Effect.ARCHIVED);
        if (!paddockStaysActive) {
            paddocks.stream().filter(p -> !p.isActive()).filter(p -> polygon.contains(p.getPolygon()))
                .forEach(p -> result.add(new PerimeterImpact.Restorable(PerimeterImpact.Kind.PADDOCK, p.getId(), null, false)));
        }
        for (Track track : activeTracks()) {
            boolean areaStaysActive = track.area().isPresent() && affected.stream()
                .noneMatch(a -> a.kind() == PerimeterImpact.Kind.TRACK_AREA && a.trackId().equals(track.getId())
                    && a.effect() == PerimeterImpact.Effect.ARCHIVED);
            if (!areaStaysActive) {
                track.getAreas().stream().filter(a -> !a.isActive()).filter(a -> polygon.contains(a.getPolygon()))
                    .forEach(a -> result.add(new PerimeterImpact.Restorable(PerimeterImpact.Kind.TRACK_AREA, a.getId(), track.getId(), false)));
            }
            track.getGates().stream().filter(g -> !g.isActive()).filter(g -> g.getLine().isInside(polygon))
                .forEach(g -> result.add(new PerimeterImpact.Restorable(PerimeterImpact.Kind.GATE, g.getId(), track.getId(), false)));
        }
        return result;
    }

    private void applyEffect(PerimeterImpact.Affected item, GeoPolygon polygon, Instant now) {
        switch (item.kind()) {
            case PADDOCK -> {
                SitePolygon paddock = paddock().orElseThrow();
                if (item.effect() == PerimeterImpact.Effect.ARCHIVED) paddock.archive(now);
                else paddock.reshape(paddock.getPolygon().clipTo(polygon).polygon());
                record(new PaddockChanged(id, now));
            }
            case TRACK_AREA -> {
                Track track = track(item.trackId());
                SitePolygon area = track.area().orElseThrow();
                if (item.effect() == PerimeterImpact.Effect.ARCHIVED) area.archive(now);
                else area.reshape(area.getPolygon().clipTo(polygon).polygon());
                record(new TrackAreaChanged(id, track.getId(), now));
            }
            case GATE -> {
                Track track = track(item.trackId());
                TrackGate gate = track.gate().orElseThrow();
                track.archiveGate(gate, now);
                record(new GateArchived(id, track.getId(), gate.getId(), now));
            }
        }
    }

    private boolean isActiveElement(PerimeterImpact.RestoreRef ref) {
        return switch (ref.kind()) {
            case PADDOCK -> paddock().filter(p -> p.getId().equals(ref.id())).isPresent();
            case TRACK_AREA -> activeTracks().stream().anyMatch(t -> t.area().filter(a -> a.getId().equals(ref.id())).isPresent());
            case GATE -> activeTracks().stream().anyMatch(t -> t.gate().filter(g -> g.getId().equals(ref.id())).isPresent());
        };
    }

    private void restoreElement(PerimeterImpact.Restorable item, Instant now) {
        switch (item.kind()) {
            case PADDOCK -> {
                paddocks.stream().filter(p -> p.getId().equals(item.id())).findFirst().orElseThrow().restore();
                record(new PaddockChanged(id, now));
            }
            case TRACK_AREA -> {
                Track track = track(item.trackId());
                track.restoreArea(track.getAreas().stream().filter(a -> a.getId().equals(item.id())).findFirst().orElseThrow());
                record(new TrackAreaChanged(id, track.getId(), now));
            }
            case GATE -> {
                Track track = track(item.trackId());
                track.restoreGate(track.getGates().stream().filter(g -> g.getId().equals(item.id())).findFirst().orElseThrow());
                record(new GateRestored(id, track.getId(), item.id(), now));
            }
        }
    }

    private Track trackOfGate(SiteElementId gateId) {
        return activeTracks().stream()
            .filter(t -> t.getGates().stream().anyMatch(g -> g.getId().equals(gateId)))
            .findFirst()
            .orElseThrow(() -> new NotRestorableException("Gate " + gateId + " cannot be restored with this perimeter"));
    }

    // ── Consultas ───────────────────────────────────────────────────────────────────────

    public Track track(TrackId trackId) {
        return findTrack(trackId).orElseThrow(() -> new TrackNotFoundException(trackId));
    }

    public Optional<Track> findTrack(TrackId trackId) {
        return tracks.stream().filter(track -> track.getId().equals(trackId)).findFirst();
    }

    public Track trackOfLayout(LayoutId layoutId) {
        return tracks.stream()
            .filter(track -> track.hasLayout(layoutId))
            .findFirst()
            .orElseThrow(() -> new LayoutNotFoundException(layoutId));
    }

    public List<Track> activeTracks() {
        return tracks.stream().filter(Track::isActive).toList();
    }

    public boolean isActive() {
        return status.isActive();
    }

    public boolean isNew() {
        return version == null;
    }

    /** Devuelve y vacía los eventos registrados desde la última llamada. */
    public List<DomainEvent> pullDomainEvents() {
        List<DomainEvent> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    // ── Internos ────────────────────────────────────────────────────────────────────────

    private void rejectDuplicateTrack(TrackSpec spec, TrackId ignoring) {
        findDuplicateTrack(spec, ignoring).ifPresent(existing -> {
            throw new DuplicateTrackException(existing, existing.getName().similarityTo(spec.name()));
        });
    }

    private Optional<Track> findDuplicateTrack(TrackSpec spec, TrackId ignoring) {
        return tracks.stream()
            .filter(track -> !track.getId().equals(ignoring))
            .filter(track -> track.isDuplicateOf(spec))
            .findFirst();
    }

    private void requireActive() {
        if (!isActive()) throw new MergedCatalogItemException("Venue", id.value(), mergedInto.value());
    }

    private void touch(Instant now) {
        updatedAt = now;
    }

    private void record(DomainEvent event) {
        domainEvents.add(event);
    }

    // ── Getters ─────────────────────────────────────────────────────────────────────────

    public VenueId getId() {
        return id;
    }

    public VenueName getName() {
        return name;
    }

    public CountryCode getCountryCode() {
        return countryCode;
    }

    public GeoPoint getLocation() {
        return location;
    }

    /** Id del proveedor de mapas, o {@code null}. */
    public ExternalPlaceId getExternalPlaceId() {
        return externalPlaceId;
    }

    public CatalogStatus getStatus() {
        return status;
    }

    /** Venue canónico si este está {@code MERGED}; si no, {@code null}. */
    public VenueId getMergedInto() {
        return mergedInto;
    }

    /** Usuario que lo propuso, o {@code null} para los datos iniciales del catálogo. */
    public UserId getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** Versión optimista; {@code null} mientras no se ha persistido. */
    public Long getVersion() {
        return version;
    }

    /** Perímetre (R4), o {@code null} si està pendent. */
    public GeoPolygon getPerimeter() {
        return perimeter;
    }

    /** Paddock actiu (R5). */
    public Optional<SitePolygon> paddock() {
        return paddocks.stream().filter(SitePolygon::isActive).findFirst();
    }

    /** Tots els paddocks, també els arxivats (R85). */
    public List<SitePolygon> getPaddocks() {
        return Collections.unmodifiableList(paddocks);
    }

    /** Todos los tracks, incluidos los {@code MERGED}. */
    public List<Track> getTracks() {
        return Collections.unmodifiableList(tracks);
    }
}
