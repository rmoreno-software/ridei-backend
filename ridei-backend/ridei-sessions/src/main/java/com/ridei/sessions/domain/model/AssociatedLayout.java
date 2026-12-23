package com.ridei.sessions.domain.model;

/**
 * Traçat associat a la sessió, encara que no es pugui cronometrar: {@code timeable} és
 * {@code false} si no té meta o dibuix (R86, sense voltes).
 */
public record AssociatedLayout(LayoutId id, String name, boolean timeable) {

    public AssociatedLayout {
        if (id == null) throw new IllegalArgumentException("Layout id is required");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Layout name is required");
    }
}
