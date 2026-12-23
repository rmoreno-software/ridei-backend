package com.ridei.circuits.domain.model;

import java.util.List;

/**
 * Impacte d'un perímetre nou (C§1.2 preview, R85): què es retalla o s'arxiva, què es pot
 * recuperar, i si cal confirmar l'arxivat del paddock.
 */
public record PerimeterImpact(
    List<Affected> affected,
    List<Restorable> restorable,
    boolean paddockArchiveNeedsConfirmation
) {

    public enum Kind { PADDOCK, TRACK_AREA, GATE }

    public enum Effect { CLIPPED, ARCHIVED }

    public PerimeterImpact {
        affected = List.copyOf(affected);
        restorable = List.copyOf(restorable);
    }

    /** {@code trackId} nul per al paddock. */
    public record Affected(Kind kind, SiteElementId id, TrackId trackId, Effect effect) {
    }

    /** A F1, {@code selectedByDefault} sempre és {@code false} (C§1.2). */
    public record Restorable(Kind kind, SiteElementId id, TrackId trackId, boolean selectedByDefault) {
    }

    /** Element que l'administrador demana recuperar ({@code restore[]} del PUT). */
    public record RestoreRef(Kind kind, SiteElementId id) {
    }
}
