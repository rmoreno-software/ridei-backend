package com.ridei.circuits.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import com.ridei.circuits.domain.exception.DuplicateLayoutException;
import com.ridei.circuits.domain.exception.GateAlreadyExistsException;
import com.ridei.circuits.domain.exception.GateNotFoundException;
import com.ridei.circuits.domain.exception.GateProposalsDisabledException;
import com.ridei.circuits.domain.exception.NotATrailNetworkException;
import com.ridei.circuits.domain.exception.InvalidMergeException;
import com.ridei.circuits.domain.exception.LayoutNotFoundException;
import com.ridei.circuits.domain.exception.MergedCatalogItemException;
import com.ridei.circuits.domain.exception.TrailNetworkHasNoLayoutsException;

/**
 * Pista de un venue para una disciplina. Entidad interna del agregado {@link Venue}.
 *
 * <p>Invariante: si tiene layouts activos, exactamente uno es el default. El primero que se
 * crea pasa a serlo.
 */
public final class Track {

    private final TrackId id;
    private final TrackType type;
    private Discipline discipline;
    private TrackName name;
    private CatalogStatus status;
    private TrackId mergedInto;
    private final Instant createdAt;
    private final List<Layout> layouts;
    private boolean gateProposalsDisabled;
    /** Àrea de la pista (R56): com a molt una activa; les arxivades (R85) es conserven. */
    private final List<SitePolygon> areas;
    /** Porta (R6): com a molt una activa; les arxivades (R85) es conserven. */
    private final List<TrackGate> gates;

    private Track(
        TrackId id,
        TrackType type,
        Discipline discipline,
        TrackName name,
        CatalogStatus status,
        TrackId mergedInto,
        Instant createdAt,
        List<Layout> layouts,
        boolean gateProposalsDisabled,
        List<SitePolygon> areas,
        List<TrackGate> gates
    ) {
        this.gateProposalsDisabled = gateProposalsDisabled;
        this.areas = areas;
        this.gates = gates;
        this.id = id;
        this.type = type;
        this.discipline = discipline;
        this.name = name;
        this.status = status;
        this.mergedInto = mergedInto;
        this.createdAt = createdAt;
        this.layouts = layouts;
    }

    static Track create(TrackSpec spec, TrackType type, Instant now) {
        return new Track(
            TrackId.newId(), type, spec.discipline(), spec.name(), CatalogStatus.PENDING_REVIEW, null, now, new ArrayList<>(),
            false, new ArrayList<>(), new ArrayList<>()
        );
    }

    public static Track reconstitute(
        TrackId id,
        TrackType type,
        Discipline discipline,
        TrackName name,
        CatalogStatus status,
        TrackId mergedInto,
        Instant createdAt,
        List<Layout> layouts
    ) {
        return reconstitute(id, type, discipline, name, status, mergedInto, createdAt, layouts, false, List.of(), List.of());
    }

    public static Track reconstitute(
        TrackId id,
        TrackType type,
        Discipline discipline,
        TrackName name,
        CatalogStatus status,
        TrackId mergedInto,
        Instant createdAt,
        List<Layout> layouts,
        boolean gateProposalsDisabled,
        List<SitePolygon> areas,
        List<TrackGate> gates
    ) {
        if (id == null || type == null || discipline == null || name == null || status == null || createdAt == null) {
            throw new IllegalArgumentException("Track id, type, discipline, name, status and creation date are required");
        }
        if (areas != null && areas.stream().filter(SitePolygon::isActive).count() > 1) {
            throw new IllegalArgumentException("Track " + id + " has more than one active area");
        }
        if (gates != null && gates.stream().filter(TrackGate::isActive).count() > 1) {
            throw new IllegalArgumentException("Track " + id + " has more than one active gate");
        }
        return new Track(id, type, discipline, name, status, mergedInto, createdAt,
            new ArrayList<>(layouts == null ? List.of() : layouts),
            gateProposalsDisabled,
            new ArrayList<>(areas == null ? List.of() : areas),
            new ArrayList<>(gates == null ? List.of() : gates));
    }

    /** Mismo venue + misma disciplina + nombre similar ⇒ es el mismo track. */
    public boolean isDuplicateOf(TrackSpec candidate) {
        return isActive() && discipline == candidate.discipline() && name.isSimilarTo(candidate.name());
    }

    Layout addLayout(LayoutSpec spec, Instant now) {
        requireActive();
        if (type == TrackType.TRAIL_NETWORK) throw new TrailNetworkHasNoLayoutsException(id);
        rejectEquivalentLayout(spec, null);
        Layout layout = Layout.create(spec, now);
        adopt(layout);
        return layout;
    }

    void setDefaultLayout(LayoutId layoutId) {
        requireActive();
        Layout target = activeLayout(layoutId);
        layouts.forEach(Layout::unmarkDefault);
        target.markDefault();
        ensureSingleDefault();
    }

    void verifyLayout(LayoutId layoutId) {
        layout(layoutId).verify();
    }

    void correctLayout(LayoutId layoutId, LayoutCorrection correction) {
        requireActive();
        Layout layout = activeLayout(layoutId);
        LayoutSpec corrected = correction.applyTo(layout.spec());
        rejectEquivalentLayout(corrected, layoutId);
        // Primero el dibujo: es lo único que puede fallar (meta que no lo corta) y así no queda
        // nada corregido a medias.
        if (correction.path() != null || correction.finishLine() != null) {
            layout.redraw(correction.path(), correction.finishLine());
        }
        layout.correct(corrected);
    }

    /** Fusiona dos layouts de este track. Si el origen era el default, el destino pasa a serlo. */
    void mergeLayouts(LayoutId sourceId, LayoutId targetId) {
        requireActive();
        if (sourceId.equals(targetId)) throw new InvalidMergeException("A layout cannot be merged into itself");
        Layout source = activeLayout(sourceId);
        Layout target = activeLayout(targetId);
        boolean sourceWasDefault = source.isDefault();
        source.markMergedInto(target.getId());
        if (sourceWasDefault) target.markDefault();
        ensureSingleDefault();
    }

    /**
     * Incorpora los layouts de {@code source} (duplicado de este track): los equivalentes se
     * marcan {@code MERGED} y los demás se mueven aquí sin ser default. {@code source} queda
     * {@code MERGED} apuntando a este track.
     */
    TrackAbsorption absorb(Track source) {
        requireActive();
        source.requireActive();
        if (source.id.equals(id)) throw new InvalidMergeException("A track cannot be merged into itself");
        if (source.discipline != discipline) throw new InvalidMergeException("Tracks of different disciplines cannot be merged");

        List<LayoutId> moved = new ArrayList<>();
        List<TrackAbsorption.MergedLayout> merged = new ArrayList<>();
        for (Layout layout : source.activeLayouts()) {
            Optional<Layout> equivalent = findEquivalentLayout(layout.spec(), null);
            if (equivalent.isPresent()) {
                layout.markMergedInto(equivalent.get().getId());
                merged.add(new TrackAbsorption.MergedLayout(layout.getId(), equivalent.get().getId()));
            } else {
                source.layouts.remove(layout);
                layout.unmarkDefault();
                adopt(layout);
                moved.add(layout.getId());
            }
        }
        source.markMergedInto(id);
        ensureSingleDefault();
        return new TrackAbsorption(moved, merged);
    }

    void verify() {
        requireActive();
        status = CatalogStatus.VERIFIED;
    }

    // ── Porta (R6, R58–R60) ─────────────────────────────────────────────────────────────

    /** Crea o mou la porta (administrador, R59): queda VERIFIED i torna a acceptar propostes (R58). */
    TrackGate placeGate(GateLine line, Instant now) {
        requireTrailNetwork();
        gateProposalsDisabled = false;
        Optional<TrackGate> current = gate();
        if (current.isPresent()) {
            current.get().move(line);
            return current.get();
        }
        TrackGate gate = TrackGate.create(line, GateStatus.VERIFIED, now);
        gates.add(gate);
        return gate;
    }

    /** Porta d'un pilot (R8, R58): pendent. Una sola per pista (R6). */
    TrackGate createRiderGate(GateLine line, Instant now) {
        requireTrailNetwork();
        if (gate().isPresent()) throw new GateAlreadyExistsException();
        if (gateProposalsDisabled) throw new GateProposalsDisabledException();
        TrackGate gate = TrackGate.create(line, GateStatus.PENDING_REVIEW, now);
        gates.add(gate);
        return gate;
    }

    TrackGate requireGate() {
        requireTrailNetwork();
        return gate().orElseThrow(GateNotFoundException::new);
    }

    /** Esborra la porta (R60): la fila desapareix (no s'arxiva). */
    TrackGate deleteGate() {
        TrackGate gate = requireGate();
        gates.remove(gate);
        return gate;
    }

    /** {@code true} si ha canviat. */
    boolean setGateProposalsDisabled(boolean disabled) {
        requireTrailNetwork();
        boolean changed = gateProposalsDisabled != disabled;
        gateProposalsDisabled = disabled;
        return changed;
    }

    void archiveGate(TrackGate gate, Instant now) {
        gate.archive(now);
    }

    /** Recupera una porta arxivada (R85). Amb una altra porta activa, 409 (R6, END-89). */
    void restoreGate(TrackGate gate) {
        if (gate().isPresent()) throw new GateAlreadyExistsException();
        gate.restore();
    }

    void requireTrailNetwork() {
        requireActive();
        if (type != TrackType.TRAIL_NETWORK) throw new NotATrailNetworkException();
    }

    // ── Àrea (R56) ──────────────────────────────────────────────────────────────────────

    /** {@code true} si ha canviat. Conserva l'id si ja en tenia una d'activa. */
    boolean setArea(GeoPolygon polygon) {
        requireActive();
        Optional<SitePolygon> current = area();
        if (current.isPresent()) {
            if (current.get().getPolygon().equals(polygon)) return false;
            current.get().reshape(polygon);
            return true;
        }
        areas.add(SitePolygon.create(polygon));
        return true;
    }

    /** {@code true} si n'hi havia. */
    boolean removeArea() {
        requireActive();
        Optional<SitePolygon> current = area();
        current.ifPresent(areas::remove);
        return current.isPresent();
    }

    void restoreArea(SitePolygon area) {
        area.restore();
    }

    void correct(TrackSpec corrected) {
        requireActive();
        discipline = corrected.discipline();
        name = corrected.name();
    }

    void markMergedInto(TrackId target) {
        requireActive();
        status = CatalogStatus.MERGED;
        mergedInto = target;
    }

    void requireActive() {
        if (!isActive()) throw new MergedCatalogItemException("Track", id.value(), mergedInto.value());
    }

    private void adopt(Layout layout) {
        if (activeLayouts().isEmpty()) layout.markDefault();
        layouts.add(layout);
        ensureSingleDefault();
    }

    private void rejectEquivalentLayout(LayoutSpec spec, LayoutId ignoring) {
        findEquivalentLayout(spec, ignoring).ifPresent(existing -> {
            throw new DuplicateLayoutException(existing, existing.getName().similarityTo(spec.name()));
        });
    }

    private Optional<Layout> findEquivalentLayout(LayoutSpec spec, LayoutId ignoring) {
        return activeLayouts().stream()
            .filter(layout -> !layout.getId().equals(ignoring))
            .filter(layout -> layout.isEquivalentTo(spec))
            .findFirst();
    }

    private void ensureSingleDefault() {
        List<Layout> active = activeLayouts();
        long defaults = active.stream().filter(Layout::isDefault).count();
        if (!active.isEmpty() && defaults != 1) {
            throw new IllegalStateException("Track " + id + " must have exactly one default layout, found " + defaults);
        }
    }

    public boolean isActive() {
        return status.isActive();
    }

    public TrackSpec spec() {
        return new TrackSpec(discipline, name);
    }

    public boolean hasLayout(LayoutId layoutId) {
        return layouts.stream().anyMatch(layout -> layout.getId().equals(layoutId));
    }

    public Layout layout(LayoutId layoutId) {
        return layouts.stream()
            .filter(layout -> layout.getId().equals(layoutId))
            .findFirst()
            .orElseThrow(() -> new LayoutNotFoundException(layoutId));
    }

    private Layout activeLayout(LayoutId layoutId) {
        Layout layout = layout(layoutId);
        layout.requireActive();
        return layout;
    }

    public List<Layout> activeLayouts() {
        return layouts.stream().filter(Layout::isActive).toList();
    }

    public Optional<Layout> defaultLayout() {
        return layouts.stream().filter(Layout::isActive).filter(Layout::isDefault).findFirst();
    }

    public TrackId getId() {
        return id;
    }

    public TrackType getType() {
        return type;
    }

    public boolean isTrailNetwork() {
        return type == TrackType.TRAIL_NETWORK;
    }

    public Discipline getDiscipline() {
        return discipline;
    }

    public TrackName getName() {
        return name;
    }

    public CatalogStatus getStatus() {
        return status;
    }

    /** Track canónico si este está {@code MERGED}; si no, {@code null}. */
    public TrackId getMergedInto() {
        return mergedInto;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isGateProposalsDisabled() {
        return gateProposalsDisabled;
    }

    /** Porta activa. */
    public Optional<TrackGate> gate() {
        return gates.stream().filter(TrackGate::isActive).findFirst();
    }

    /** Àrea activa. */
    public Optional<SitePolygon> area() {
        return areas.stream().filter(SitePolygon::isActive).findFirst();
    }

    /** Totes les àrees, també les arxivades. */
    public List<SitePolygon> getAreas() {
        return Collections.unmodifiableList(areas);
    }

    /** Totes les portes, també les arxivades. */
    public List<TrackGate> getGates() {
        return Collections.unmodifiableList(gates);
    }

    /** Todos los layouts, incluidos los {@code MERGED}. */
    public List<Layout> getLayouts() {
        return Collections.unmodifiableList(layouts);
    }
}
