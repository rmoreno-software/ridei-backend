package com.ridei.sessions.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.ridei.sessions.domain.service.LapSpeedBackfill;
import com.ridei.sessions.domain.service.LapTimer;
import com.ridei.sessions.domain.service.ProcessingPolicy;
import com.ridei.sessions.domain.service.SessionProcessor;
import com.ridei.sessions.domain.service.TimedRun;

/**
 * Sesión (tanda) grabada por un piloto en un trazado con una de sus motos. Raíz del agregado.
 *
 * <p>La telemetría bruta no forma parte del agregado en memoria (es grande y los listados no la
 * necesitan): se guarda aparte y se pasa explícitamente a {@link #record} y {@link #retime}.
 * Las vueltas siempre son el resultado de cronometrar esa telemetría sobre {@link #layout()}.
 *
 * <p>sesiones-enduro: la associació amb el catàleg ({@link #association()}) és la font de veritat
 * del recinte, la pista i el traçat. {@link #layout()} només hi és amb el model {@code LAYOUT} i
 * un traçat cronometrable; si no, és {@code null}. La resta del processament (model, perfil,
 * estat, mètriques, parades…) és a {@link #processing()}.
 */
public final class Session {

    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_NOTES_LENGTH = 2000;

    private final SessionId id;
    private final RiderId riderId;
    private final MotorbikeSnapshot motorbike;
    private final Instant startedAt;
    private final Instant endedAt;
    private final Instant createdAt;
    private LayoutSnapshot layout;
    private SessionAssociation association;
    private SessionProcessing processing;
    private Continuation continuation;
    private final List<Pause> pauses;
    private String name;
    private Conditions conditions;
    private String notes;
    private final RecordingTimeZone timeZone;
    private LapTiming timing;
    private Instant updatedAt;

    private Session(
        SessionId id, RiderId riderId, SessionAssociation association, LayoutSnapshot layout, MotorbikeSnapshot motorbike,
        String name, Conditions conditions, String notes, RecordingTimeZone timeZone, Instant startedAt, Instant endedAt,
        LapTiming timing, SessionProcessing processing, Continuation continuation, List<Pause> pauses,
        Instant createdAt, Instant updatedAt
    ) {
        if (association == null || processing == null) throw new IllegalArgumentException("Association and processing are required");
        if (processing.timingModel() == TimingModel.LAYOUT && processing.state() != ProcessingState.PENDING
            && layout == null && !timing.laps().isEmpty()) {
            throw new IllegalArgumentException("Laps on a layout need the layout snapshot");
        }
        this.id = id;
        this.riderId = riderId;
        this.association = association;
        this.processing = processing;
        this.continuation = continuation != null ? continuation : Continuation.NONE;
        this.pauses = pauses == null ? List.of() : List.copyOf(pauses);
        this.layout = layout;
        this.motorbike = motorbike;
        this.name = name;
        this.conditions = conditions;
        this.notes = notes;
        this.timeZone = timeZone;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
        this.timing = timing;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * Sesión recién subida por el logger: se cronometra ya.
     *
     * @param timeZone zona horaria del móvil al empezar a grabar; {@code null} si la app no la
     *                 envía o no era válida (R16)
     */
    public static Session record(
        SessionId id, RiderId riderId, LayoutSnapshot layout, MotorbikeSnapshot motorbike,
        String name, Conditions conditions, String notes, RecordingTimeZone timeZone, Telemetry telemetry, Instant now
    ) {
        if (id == null || riderId == null) throw new IllegalArgumentException("Session and rider ids are required");
        if (layout == null || motorbike == null) throw new IllegalArgumentException("Layout and motorbike are required");
        if (telemetry == null) throw new IllegalArgumentException("Telemetry is required");
        LapTiming timing = LapTimer.time(telemetry, layout.geometry()).timing();
        return new Session(
            id, riderId, legacyAssociation(layout), layout, motorbike,
            normalizedName(name, layout.layoutName()), conditions != null ? conditions : Conditions.UNKNOWN, normalizedNotes(notes),
            timeZone, telemetry.startedAt(), telemetry.endedAt(), timing,
            SessionProcessing.closedCircuit(TraceBounds.of(telemetry)), Continuation.NONE, List.of(), now, now);
    }

    /**
     * Sessió acabada de pujar i encara sense processar (C§1.7, {@code PENDING}). L'associació i la
     * moto ja estan decidides, i per tant el model i el perfil (R54). La processa
     * {@link #applyProcessing}, ara o en segon pla (D2).
     *
     * @param altitudeSource la que demana l'app; {@code null}: la que porten les mostres
     */
    public static Session received(
        SessionId id, RiderId riderId, SessionAssociation association, MotorbikeSnapshot motorbike,
        String name, Conditions conditions, String notes, RecordingTimeZone timeZone, Telemetry telemetry, List<Pause> pauses,
        AltitudeSource altitudeSource, Continuation continuation, Instant now
    ) {
        if (id == null || riderId == null) throw new IllegalArgumentException("Session and rider ids are required");
        if (association == null || motorbike == null) throw new IllegalArgumentException("Association and motorbike are required");
        if (telemetry == null) throw new IllegalArgumentException("Telemetry is required");
        ProcessingPolicy.Decision decision = ProcessingPolicy.decide(association.track(), association.layout() != null, motorbike.categoryGroup());
        AltitudeSource altitude = altitudeSource != null ? altitudeSource : telemetry.detectedAltitudeSource();
        return new Session(
            id, riderId, association, null, motorbike,
            normalizedName(name, layoutName(association)), conditions != null ? conditions : Conditions.UNKNOWN, normalizedNotes(notes),
            timeZone, telemetry.startedAt(), telemetry.endedAt(), LapTiming.NONE,
            SessionProcessing.pending(decision.timingModel(), decision.profile(), TraceBounds.of(telemetry), altitude),
            continuation, pauses, now, now);
    }

    /** Sessió anterior a sesiones-enduro, o pujada per l'app antiga amb traçat: circuit tancat, tot fixat. */
    public static Session reconstitute(
        SessionId id, RiderId riderId, LayoutSnapshot layout, MotorbikeSnapshot motorbike,
        String name, Conditions conditions, String notes, RecordingTimeZone timeZone, Instant startedAt, Instant endedAt,
        LapTiming timing, Instant createdAt, Instant updatedAt
    ) {
        return new Session(id, riderId, legacyAssociation(layout), layout, motorbike, name, conditions, notes, timeZone,
            startedAt, endedAt, timing, SessionProcessing.closedCircuit(null), Continuation.NONE, List.of(), createdAt, updatedAt);
    }

    public static Session reconstitute(
        SessionId id, RiderId riderId, SessionAssociation association, LayoutSnapshot layout, MotorbikeSnapshot motorbike,
        String name, Conditions conditions, String notes, RecordingTimeZone timeZone, Instant startedAt, Instant endedAt,
        LapTiming timing, SessionProcessing processing, Continuation continuation, List<Pause> pauses,
        Instant createdAt, Instant updatedAt
    ) {
        return new Session(id, riderId, association, layout, motorbike, name, conditions, notes, timeZone, startedAt, endedAt,
            timing, processing, continuation, pauses, createdAt, updatedAt);
    }

    /** Associació d'una sessió cronometrada sobre un traçat triat pel pilot (R89: fixada als tres nivells). */
    private static SessionAssociation legacyAssociation(LayoutSnapshot layout) {
        return SessionAssociation.fixedLayout(
            new VenueRef(layout.venueId(), layout.venueName()), null,
            new AssociatedLayout(layout.layoutId(), layout.layoutName(), true));
    }

    // ── Comportamiento ──────────────────────────────────────────────────────────────────

    /**
     * Resultat de {@link SessionProcessor} (pla §1.4): reemplaça les voltes, el traçat cronometrat
     * i tot el processament, i la sessió queda {@code PROCESSED}. L'associació no canvia. No és un
     * canvi del pilot: {@code updatedAt} no es toca.
     */
    public void applyProcessing(SessionProcessor.Result result) {
        this.layout = result.layout();
        this.timing = result.timing();
        this.processing = result.processing();
    }

    /**
     * S'ha encuat un reprocessament (pla §0.10): es mostren els resultats anteriors mentrestant. Una
     * sessió que encara no s'ha processat mai continua {@code PENDING}.
     */
    public void markReprocessing() {
        if (processing.state() == ProcessingState.PENDING) return;
        this.processing = processing.withState(ProcessingState.REPROCESSING);
    }

    /**
     * Associació nova (R87, R89, R91, R62, fusions del catàleg). Les voltes i el processament
     * d'abans es queden fins que la sessió es torna a processar, que ho reemplaça tot.
     */
    public void reassociate(SessionAssociation newAssociation) {
        if (newAssociation == null) throw new IllegalArgumentException("Association is required");
        this.association = newAssociation;
    }

    /**
     * La porta s'ha validat (R53, I6): les voltes passen a {@code VERIFIED} sense tornar-les a
     * cronometrar.
     *
     * @return {@code true} si alguna volta ha canviat
     */
    public boolean gateVerified() {
        if (timing.laps().stream().noneMatch(lap -> lap.gateStatus() == GateStatus.PENDING_REVIEW)) return false;
        List<Lap> laps = timing.laps().stream()
            .map(lap -> lap.gateStatus() == GateStatus.PENDING_REVIEW ? lap.withGateStatus(GateStatus.VERIFIED) : lap).toList();
        this.timing = new LapTiming(laps, timing.sectorCount(), timing.reversedDirection());
        return true;
    }

    /**
     * La pista ha canviat la porta o les propostes sense tornar a cronometrar (C§1.4,
     * {@code GATE_PROPOSALS_CHANGED}). Només les sessions de xarxa en tenen.
     *
     * @return {@code true} si ha canviat
     */
    public boolean updateTrackContext(TrackContext context) {
        if (processing.trackContext() == null || processing.trackContext().equals(context)) return false;
        this.processing = processing.withTrackContext(context);
        return true;
    }

    /**
     * S'ha creat un traçat a la pista (R93): una sessió pendent de traçat passa a pendent de
     * triar-lo.
     *
     * @return {@code true} si ha canviat
     */
    public boolean layoutsAvailable() {
        if (association.status() != AssociationStatus.PENDING_LAYOUT) return false;
        this.association = new SessionAssociation(AssociationStatus.PENDING_LAYOUT_CHOICE, association.fixedLevel(), association.venue(),
            association.track(), null, List.of(), null);
        return true;
    }

    /** El reprocessament encuat no s'ha pogut fer (feina aparcada): es queda amb els resultats d'abans. */
    public void reprocessingAbandoned() {
        if (processing.state() != ProcessingState.REPROCESSING) return;
        this.processing = processing.withState(ProcessingState.PROCESSED);
    }

    /** El pilot ha demanat recalcular-la (C§1.8): és un canvi seu. */
    public void touch(Instant now) {
        this.updatedAt = now;
    }

    /** La sessió següent de la mateixa gravació s'ha pujat després (R63). */
    public void linkNext(SessionId next) {
        this.continuation = new Continuation(continuation.previousSessionId(), next);
    }

    /** S'ha esborrat la sessió enllaçada: l'id corresponent passa a {@code null} (C§1.8, DELETE). */
    public void unlinkContinuation(SessionId deleted) {
        SessionId previous = deleted.equals(continuation.previousSessionId()) ? null : continuation.previousSessionId();
        SessionId next = deleted.equals(continuation.nextSessionId()) ? null : continuation.nextSessionId();
        this.continuation = new Continuation(previous, next);
    }

    /** Dades per tornar-la a processar amb el catàleg actual. */
    public SessionProcessor.Input processingInput(
        Telemetry telemetry, SiteVenue venue, List<GeoPoint> excludedGateCenters, Double shortestKnownLapMeters, ProcessingSettings settings
    ) {
        return new SessionProcessor.Input(telemetry, pauses, processing.altitudeSource(), association, motorbike.categoryGroup(), venue,
            excludedGateCenters, shortestKnownLapMeters, settings);
    }

    public boolean isOwnedBy(RiderId rider) {
        return riderId.equals(rider);
    }

    public void editDetails(String newName, Conditions newConditions, String newNotes, Instant now) {
        if (newName != null) this.name = normalizedName(newName, layoutName(association));
        if (newConditions != null) this.conditions = newConditions;
        if (newNotes != null) this.notes = normalizedNotes(newNotes);
        this.updatedAt = now;
    }

    /**
     * Vuelve a cronometrar con la geometría actual del trazado (p. ej. después de corregir la
     * meta en el catálogo). El trazado tiene que ser el mismo.
     */
    public void retime(LayoutSnapshot currentLayout, Telemetry telemetry, Instant now) {
        if (!currentLayout.layoutId().equals(layout.layoutId())) {
            throw new IllegalArgumentException("A session can only be retimed on its own layout");
        }
        this.layout = currentLayout;
        this.timing = LapTimer.time(telemetry, currentLayout.geometry()).timing();
        this.updatedAt = now;
    }

    /**
     * Vueltas guardadas antes de que se calculara la velocidad: alguna sin mínima ni máxima.
     * Las cronometradas ahora siempre la llevan. Només amb un traçat: les voltes de xarxa no tenen
     * mai velocitat (C§1.8).
     */
    public boolean lacksLapSpeeds() {
        if (timingModel() != TimingModel.LAYOUT || layout == null) return false;
        return timing.laps().stream().anyMatch(lap -> lap.speed() == null);
    }

    /**
     * Rellena la velocidad de las vueltas antiguas que no la tienen, <b>sin volver a
     * cronometrar</b> (R14): las vueltas, sus tiempos y su validez no cambian, y las que ya
     * tienen rango no se tocan. Usa el trazado guardado en la sesión. No es un cambio del piloto:
     * {@code updatedAt} no se toca.
     */
    public void backfillLapSpeeds(Telemetry telemetry) {
        this.timing = LapSpeedBackfill.fill(timing, telemetry, layout.geometry());
    }

    /** Cronometraje completo (con trazas por vuelta) a partir de la telemetría guardada. */
    public TimedRun analyze(Telemetry telemetry) {
        return LapTimer.time(telemetry, layout.geometry());
    }

    /**
     * Només amb el model {@code LAYOUT} (C§1.8: {@code null} amb {@code NETWORK} i {@code NONE}).
     * En el perfil off-road, sense les voltes amb parada (R28).
     */
    public Optional<Lap> bestLap() {
        return timingModel() == TimingModel.LAYOUT ? rankable().bestLap() : Optional.empty();
    }

    /** Només amb el model {@code LAYOUT} (C§1.8); en el perfil off-road, sense les voltes amb parada (R28). */
    public Optional<IdealLap> idealLap() {
        return timingModel() == TimingModel.LAYOUT ? rankable().idealLap() : Optional.empty();
    }

    /** Les voltes que poden ser la millor, la ideal o rècord. */
    private LapTiming rankable() {
        return processing.profile() == ProcessingProfile.OFF_ROAD ? timing.withoutStopLaps() : timing;
    }

    /** Sense nom, el del traçat; sense traçat, cap (C§1.8: {@code name} nul·lable). */
    private static String normalizedName(String name, String layoutName) {
        if ((name == null || name.isBlank()) && layoutName == null) return null;
        String value = name == null || name.isBlank() ? layoutName : name.trim();
        if (value.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Session name cannot be longer than " + MAX_NAME_LENGTH + " characters");
        }
        return value;
    }

    private static String layoutName(SessionAssociation association) {
        return association.layout() != null ? association.layout().name() : null;
    }

    private static String normalizedNotes(String notes) {
        if (notes == null || notes.isBlank()) return null;
        String value = notes.trim();
        if (value.length() > MAX_NOTES_LENGTH) {
            throw new IllegalArgumentException("Session notes cannot be longer than " + MAX_NOTES_LENGTH + " characters");
        }
        return value;
    }

    // ── Getters ─────────────────────────────────────────────────────────────────────────

    public SessionId id() { return id; }
    public RiderId riderId() { return riderId; }
    public LayoutSnapshot layout() { return layout; }
    public MotorbikeSnapshot motorbike() { return motorbike; }
    public String name() { return name; }
    public Conditions conditions() { return conditions; }
    public String notes() { return notes; }
    public Optional<RecordingTimeZone> timeZone() { return Optional.ofNullable(timeZone); }
    public Instant startedAt() { return startedAt; }
    public Instant endedAt() { return endedAt; }
    public LapTiming timing() { return timing; }
    public SessionAssociation association() { return association; }
    public SessionProcessing processing() { return processing; }
    public TimingModel timingModel() { return processing.timingModel(); }
    public ProcessingState processingState() { return processing.state(); }
    public Continuation continuation() { return continuation; }
    public List<Pause> pauses() { return pauses; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}
