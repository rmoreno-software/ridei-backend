package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ridei.sessions.application.SessionDetail;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.IdealLap;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.LapSource;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.LayoutSnapshot;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RecordingTimeZone;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.SessionProcessing;
import com.ridei.sessions.domain.model.StopKind;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackType;

/**
 * Resumen de sesión con la tabla de vueltas y sectores (C§1.8). Tiempos en milisegundos. Los campos
 * nulos se serializan como {@code null}.
 *
 * @param timeZone         zona horaria del móvil al empezar a grabar (día de rodada, R16);
 *                         {@code null} si se subió sin zona o con una no válida
 * @param hasStoredSamples tiene muestras guardadas: se puede recalcular y pedir sus trazas (R27)
 * @param venue            {@code null} sin recinto
 * @param track            {@code null} sin recinto o pendiente de elegir pista
 * @param trackName        compatibilidad: es {@code track.name}
 * @param layout           {@code null} sin trazado: red, trial, sin recinto o pendiente
 * @param metrics          {@code null} mientras es {@code PENDING} o sin traza (R67)
 * @param speed            mínima y máxima de la tanda entre las vueltas válidas sin parada (R8);
 *                         {@code null} si ninguna tiene rango o con los modelos {@code NETWORK} y {@code NONE}
 * @param gateProposal     {@code null} si la pista tiene puerta, si las propuestas están desactivadas o si no hay
 * @param gateMarking      {@code null} si la sesión no es de una pista {@code TRAIL_NETWORK}
 */
public record SessionDetailResponseDTO(
    UUID id,
    String name,
    Instant startedAt,
    Instant endedAt,
    String timeZone,
    boolean hasStoredSamples,
    ProcessingState processingState,
    VenueDTO venue,
    TrackDTO track,
    String trackName,
    LayoutDTO layout,
    AssociationDTO association,
    TimingModel timingModel,
    ProcessingProfile processingProfile,
    boolean outsideVenue,
    ContinuationDTO continuation,
    MotorbikeDTO motorbike,
    ConditionsDTO conditions,
    String notes,
    MetricsDTO metrics,
    List<StopDTO> stops,
    List<PaddockTripDTO> paddockTrips,
    boolean personalBest,
    BestLapDTO bestLap,
    IdealSummaryDTO idealLap,
    int lapCount,
    int validLapCount,
    SpeedRangeDTO speed,
    List<LapDTO> laps,
    GateProposalDTO gateProposal,
    GateMarkingDTO gateMarking
) {
    public record VenueDTO(UUID id, String name) {}

    public record TrackDTO(UUID id, String name, String discipline, TrackType type) {}

    /**
     * @param lengthMeters      {@code null} si el trazado no tiene dibujo
     * @param sectorCount       {@code null} si el trazado no es cronometrable
     * @param reversedDirection la tanda se rodó al revés que el sentido del catálogo; los tiempos
     *                          valen, pero conviene revisar el sentido del trazado
     * @param timeable          {@code false} si el trazado no tiene meta o dibujo: sin vueltas (R86)
     */
    public record LayoutDTO(UUID id, String name, Integer lengthMeters, Integer sectorCount, boolean reversedDirection, boolean timeable) {}

    /**
     * @param candidates   solo con {@code VENUE_TIE}; si no, vacía
     * @param suggestedPin solo con {@code NO_VENUE} (END-19)
     */
    public record AssociationDTO(AssociationStatus status, FixedLevel fixedLevel, List<VenueDTO> candidates, PointDTO suggestedPin) {}

    public record PointDTO(double latitude, double longitude) {
        static PointDTO of(GeoPoint p) {
            return p == null ? null : new PointDTO(p.latitude(), p.longitude());
        }
    }

    public record ContinuationDTO(UUID previousSessionId, UUID nextSessionId) {}

    public record MotorbikeDTO(UUID id, String name, String category, String categoryGroup) {
        public static MotorbikeDTO fromDomain(MotorbikeSnapshot m) {
            return new MotorbikeDTO(m.motorbikeId().value(), m.displayName(), m.category(), m.categoryGroup());
        }
    }

    /** @param elevationGainMeters {@code null} si la sesión no tiene altitud */
    public record MetricsDTO(
        long durationMillis, long movingMillis, long distanceMeters, Long elevationGainMeters, AltitudeSource altitudeSource, int stopCount
    ) {}

    /** @param inPaddock solo en pistas {@code TRAIL_NETWORK}; si no, {@code null} (END-90) */
    public record StopDTO(Instant startedAt, long durationMillis, StopKind kind, Boolean inPaddock) {}

    public record PaddockTripDTO(Instant startedAt, long durationMillis) {}

    public record BestLapDTO(int number, long timeMillis) {}

    /** @param gainMillis lo que la ideal mejora a la mejor vuelta real */
    public record IdealSummaryDTO(long timeMillis, long gainMillis) {}

    /** @param line {@code [izquierda, derecha]} mirando en el sentido de la puerta */
    public record GateProposalDTO(List<PointDTO> line, int crossingCount, int lapCount, boolean discardedByMe) {}

    /** @param reason {@code null} si {@code allowed} */
    public record GateMarkingDTO(boolean allowed, SessionDetail.GateMarkingReason reason) {}

    /**
     * @param timeMillis            {@code null} en una vuelta de red con un hueco de más de 30 s en la puerta (R69)
     * @param startedAt             {@code null} si ese hueco está en el cruce de inicio
     * @param netTimeMillis         tiempo menos las paradas (R28); {@code null} sin parada
     * @param direction             vueltas de red: {@code GATE} o {@code REVERSE}; {@code null} en circuito cerrado
     * @param sectorsMillis         {@code null} en un sector si no se detectó su puerta
     * @param bestSectors           el sector es el mejor de la sesión (solo vueltas válidas)
     * @param deltaToBestMillis     diferencia con la mejor vuelta (solo vueltas válidas)
     * @param speed                 mínima y máxima de la vuelta; {@code null} en la red y en sesiones antiguas sin rellenar
     * @param hasStop               la vuelta tiene una parada (R24, R28)
     * @param outsidePerimeter      {@code null} si el recinto no tiene perímetro (R53)
     * @param gateStatus            estado de la puerta con que se cronometró; {@code null} en circuito cerrado
     */
    public record LapDTO(
        int number,
        Instant startedAt,
        Long timeMillis,
        Long netTimeMillis,
        LapDirection direction,
        List<Long> sectorsMillis,
        List<Boolean> bestSectors,
        double distanceMeters,
        LapValidity validity,
        boolean best,
        Long deltaToBestMillis,
        SpeedRangeDTO speed,
        Boolean hasStop,
        Boolean outsidePerimeter,
        GateStatus gateStatus,
        LapSource source
    ) {}

    public static SessionDetailResponseDTO fromDetail(SessionDetail detail) {
        Session s = detail.session();
        SessionAssociation a = s.association();
        SessionProcessing p = s.processing();
        // R29, C§1.8: con NETWORK y NONE no hay récord, mejor vuelta, ideal ni rango.
        boolean layoutModel = s.timingModel() == TimingModel.LAYOUT;
        Optional<Lap> best = layoutModel ? s.bestLap() : Optional.empty();
        Optional<IdealLap> ideal = layoutModel ? s.idealLap() : Optional.empty();
        List<Long> bestSectors = bestSectors(s);
        List<LapDTO> laps = s.timing().laps().stream().map(lap -> {
            List<Boolean> isBest = new ArrayList<>();
            for (int k = 0; k < lap.sectorMillis().size(); k++) {
                Long sector = lap.sectorMillis().get(k);
                isBest.add(lap.isValid() && sector != null && sector.equals(bestSectors.get(k)));
            }
            return new LapDTO(
                lap.number(), lap.startedAt(), lap.durationMillis(), lap.netTimeMillis(), lap.direction(),
                lap.sectorMillis(), isBest, Math.round(lap.distanceMeters()), lap.validity(),
                best.map(b -> b.number() == lap.number()).orElse(false),
                lap.isValid() && lap.durationMillis() != null
                    ? best.map(b -> lap.durationMillis() - b.durationMillis()).orElse(null) : null,
                layoutModel ? SpeedRangeDTO.fromDomain(lap.speedRange()) : null,
                lap.hasStop(), lap.outsidePerimeter(), lap.gateStatus(), lap.source());
        }).toList();

        LayoutSnapshot snapshot = s.layout();
        LayoutDTO layout = a.layout() == null ? null : new LayoutDTO(
            a.layout().id().value(), a.layout().name(),
            snapshot != null ? (int) Math.round(snapshot.geometry().lengthMeters()) : null,
            snapshot != null ? s.timing().sectorCount() : null,
            s.timing().reversedDirection(), a.layout().timeable());
        SessionMetrics m = p.metrics();
        GateProposal proposal = detail.gateProposal();
        SessionDetail.GateMarking marking = detail.gateMarking();

        return new SessionDetailResponseDTO(
            s.id().value(), s.name(), s.startedAt(), s.endedAt(),
            s.timeZone().map(RecordingTimeZone::id).orElse(null),
            detail.hasStoredSamples(),
            s.processingState(),
            a.venue() != null ? new VenueDTO(a.venue().id().value(), a.venue().name()) : null,
            a.track() != null ? new TrackDTO(a.track().id().value(), a.track().name(), a.track().discipline(), a.track().type()) : null,
            a.track() != null ? a.track().name() : null,
            layout,
            new AssociationDTO(a.status(), a.fixedLevel(),
                a.candidates().stream().map(v -> new VenueDTO(v.id().value(), v.name())).toList(),
                PointDTO.of(a.suggestedPin())),
            s.timingModel(),
            p.profile(),
            p.outsideVenue(),
            new ContinuationDTO(
                detail.continuation().previousSessionId() != null ? detail.continuation().previousSessionId().value() : null,
                detail.continuation().nextSessionId() != null ? detail.continuation().nextSessionId().value() : null),
            MotorbikeDTO.fromDomain(s.motorbike()),
            ConditionsDTO.fromDomain(s.conditions()),
            s.notes(),
            m == null ? null : new MetricsDTO(m.durationMillis(), m.movingMillis(), m.distanceMeters(), m.elevationGainMeters(),
                m.altitudeSource(), m.stopCount()),
            p.stops().stream().map(st -> new StopDTO(st.startedAt(), st.durationMillis(), st.kind(), st.inPaddock())).toList(),
            p.paddockTrips().stream().map(t -> new PaddockTripDTO(t.startedAt(), t.durationMillis())).toList(),
            layoutModel && detail.personalBest(),
            best.map(b -> new BestLapDTO(b.number(), b.durationMillis())).orElse(null),
            ideal.flatMap(i -> best.map(b -> new IdealSummaryDTO(i.totalMillis(), b.durationMillis() - i.totalMillis()))).orElse(null),
            s.timing().laps().size(),
            s.timing().validLaps().size(),
            layoutModel ? SpeedRangeDTO.fromDomain(s.timing().speedRange()) : null,
            laps,
            proposal == null ? null : new GateProposalDTO(proposal.line().stream().map(PointDTO::of).toList(),
                proposal.crossingCount(), proposal.lapCount(), detail.proposalDiscardedByMe()),
            marking == null ? null : new GateMarkingDTO(marking.allowed(), marking.reason()));
    }

    private static List<Long> bestSectors(Session s) {
        List<Long> best = new ArrayList<>();
        for (int k = 1; k <= s.timing().sectorCount(); k++) {
            int index = k;
            best.add(s.timing().validLaps().stream()
                .map(l -> l.sector(index).orElse(null))
                .filter(v -> v != null)
                .min(Long::compare)
                .orElse(null));
        }
        return best;
    }
}
