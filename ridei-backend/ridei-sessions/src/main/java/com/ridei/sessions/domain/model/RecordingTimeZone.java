package com.ridei.sessions.domain.model;

import java.time.ZoneId;
import java.util.Optional;

/**
 * Zona horaria del móvil al empezar a grabar (R16): un identificador de la tzdb tal como llega,
 * sin normalizar (p. ej. {@code Europe/Madrid}, {@code US/Eastern}, {@code Etc/GMT+2}). La app
 * agrupa con ella las sesiones por día de rodada.
 */
public record RecordingTimeZone(String id) {

    public static final int MAX_LENGTH = 64;

    /** Solo exige texto: una zona ya guardada no se vuelve a validar al leerla. */
    public RecordingTimeZone {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Time zone id is required");
    }

    /**
     * La zona que envía la app, o vacío si no es un identificador de la tzdb del JDK (coincidencia
     * exacta, sin {@code trim}). Los desplazamientos escritos a mano ({@code +02:00},
     * {@code UTC+2}, {@code GMT+2}), que {@link ZoneId#of} sí aceptaría, no son de la tzdb.
     * Una zona no válida no rechaza la subida: la sesión se guarda sin zona.
     */
    public static Optional<RecordingTimeZone> parse(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > MAX_LENGTH) return Optional.empty();
        if (!ZoneId.getAvailableZoneIds().contains(raw)) return Optional.empty();
        return Optional.of(new RecordingTimeZone(raw));
    }
}
