package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.ridei.sessions.application.RecordSessionCommand;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.Pause;
import com.ridei.sessions.domain.model.RecordingTimeZone;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Tanda grabada por la app (C§1.7). {@code venueId}, {@code trackId} y {@code layoutId} salen del
 * catálogo de circuitos y son opcionales (R12): el backend asocia con la traza lo que falte.
 * {@code motorbikeId} sale del garaje.
 *
 * @param fixedLevel         hasta dónde eligió el piloto (R89); {@code null}: {@code LAYOUT} con trazado, si no {@code NONE}
 * @param continuesSessionId sesión anterior de la misma grabación (R63)
 * @param altitudeSource     {@code null}: la que llevan las muestras
 * @param pauses             pausas (R64); las que no acaban después de empezar se descartan sin error
 *
 * @param timeZone zona horaria (tzdb) del móvil al empezar a grabar. Opcional y sin anotaciones de
 *                 validación: una zona vacía, de más de 64 caracteres o que no es de la tzdb no hace
 *                 fallar la subida; la sesión se guarda sin zona (R16)
 */
public record RecordSessionRequestDTO(
    String venueId,
    String trackId,
    String layoutId,
    FixedLevel fixedLevel,
    @NotBlank(message = "motorbikeId is required") String motorbikeId,
    String continuesSessionId,
    AltitudeSource altitudeSource,
    List<PauseDTO> pauses,
    @Size(max = 80, message = "name cannot be longer than 80 characters") String name,
    @Valid ConditionsDTO conditions,
    @Size(max = 2000, message = "notes cannot be longer than 2000 characters") String notes,
    String timeZone,
    @NotNull(message = "samples are required")
    @Size(min = Telemetry.MIN_SAMPLES, max = Telemetry.MAX_SAMPLES, message = "samples must have between 10 and 250000 GPS fixes")
    List<SampleDTO> samples
) {
    /**
     * Una muestra del logger.
     *
     * @param t        instante del fix GPS, epoch en milisegundos
     * @param lat      latitud (grados)
     * @param lon      longitud (grados)
     * @param speed    velocidad GPS en m/s (opcional; si falta o es negativa, p. ej. -1 de iOS, se deriva de las posiciones)
     * @param accuracy precisión horizontal en metros (opcional; &gt; 25 m: se descarta el fix; si falta,
     *                 es negativa, p. ej. -1 de iOS sin señal, o no es finita, se conserva sin precisión)
     * @param lean     inclinación en grados, + derecha / − izquierda (opcional, IMU)
     */
    public record SampleDTO(
        Long t, Double lat, Double lon, Double speed, Double accuracy, Double lean, Double alt, Double altAccuracy, Double baroAlt
    ) {
        /** Vacío si el fix no es válido: se descarta esa muestra, no la sesión. */
        Optional<TelemetrySample> toDomain() {
            return TelemetrySample.fromLogger(t, lat, lon, speed, accuracy, lean, alt, altAccuracy, baroAlt);
        }
    }

    /** @param from inicio, epoch en ms · @param to fin, epoch en ms */
    public record PauseDTO(Long from, Long to) {
        Optional<Pause> toDomain() {
            if (from == null || to == null || to <= from) return Optional.empty();
            return Optional.of(new Pause(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to)));
        }
    }

    public RecordSessionCommand toCommand(SessionId sessionId, RiderId riderId) {
        return new RecordSessionCommand(
            sessionId,
            riderId,
            present(venueId) ? VenueId.of(venueId) : null,
            present(trackId) ? TrackId.of(trackId) : null,
            present(layoutId) ? LayoutId.of(layoutId) : null,
            fixedLevel,
            MotorbikeId.of(motorbikeId),
            name,
            conditions != null ? conditions.toDomain() : null,
            notes,
            RecordingTimeZone.parse(timeZone).orElse(null),
            present(continuesSessionId) ? SessionId.of(continuesSessionId) : null,
            altitudeSource,
            pauses == null ? List.of() : pauses.stream().filter(Objects::nonNull).map(PauseDTO::toDomain).flatMap(Optional::stream).toList(),
            samples.stream().filter(Objects::nonNull).map(SampleDTO::toDomain).flatMap(Optional::stream).toList());
    }

    private static boolean present(String id) {
        return id != null && !id.isBlank();
    }
}
