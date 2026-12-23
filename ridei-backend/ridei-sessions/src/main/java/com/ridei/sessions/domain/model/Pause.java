package com.ridei.sessions.domain.model;

import java.time.Instant;

/** Pausa de la gravació (R64): és una parada, mai un forat de GPS. */
public record Pause(Instant from, Instant to) {

    public Pause {
        if (from == null || to == null || !to.isAfter(from)) throw new IllegalArgumentException("A pause must end after it starts");
    }

    /**
     * C§1.7: es descarten, sense fer fallar la pujada, les pauses fora de la gravació i les que se
     * solapen amb una d'anterior. Ordenades per inici.
     */
    public static java.util.List<Pause> sanitize(java.util.List<Pause> pauses, Instant start, Instant end) {
        java.util.List<Pause> sorted = new java.util.ArrayList<>(pauses);
        sorted.sort(java.util.Comparator.comparing(Pause::from));
        java.util.List<Pause> kept = new java.util.ArrayList<>();
        for (Pause pause : sorted) {
            if (pause.from().isBefore(start) || pause.to().isAfter(end)) continue;
            if (!kept.isEmpty() && !pause.from().isAfter(kept.get(kept.size() - 1).to())) continue;
            kept.add(pause);
        }
        return java.util.List.copyOf(kept);
    }

    public boolean contains(Instant instant) {
        return !instant.isBefore(from) && !instant.isAfter(to);
    }
}
