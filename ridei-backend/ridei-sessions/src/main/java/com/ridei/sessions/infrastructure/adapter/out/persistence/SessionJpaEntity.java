package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Campos de paquete: solo los usa {@link SessionPersistenceAdapter}. */
@Entity
@Table(name = "riding_session")
class SessionJpaEntity {

    @Id
    UUID id;
    @Column(name = "rider_id", nullable = false)
    UUID riderId;
    @Column
    String name;

    @Column(name = "venue_id")
    UUID venueId;
    @Column(name = "venue_name")
    String venueName;
    @Column(name = "track_name")
    String trackName;
    @Column(name = "layout_id")
    UUID layoutId;
    @Column(name = "layout_name")
    String layoutName;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "layout_path", columnDefinition = "jsonb")
    String layoutPath;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "finish_line", columnDefinition = "jsonb")
    String finishLine;
    @Column(name = "layout_timeable")
    Boolean layoutTimeable;

    @Column(name = "track_id")
    UUID trackId;
    @Column(name = "track_discipline")
    String trackDiscipline;
    @Column(name = "track_type")
    String trackType;
    @Column(name = "association_status", nullable = false)
    String associationStatus;
    @Column(name = "fixed_level", nullable = false)
    String fixedLevel;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "venue_candidates", columnDefinition = "jsonb")
    String venueCandidates;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "suggested_pin", columnDefinition = "jsonb")
    String suggestedPin;

    @Column(name = "timing_model", nullable = false)
    String timingModel;
    @Column(name = "processing_profile", nullable = false)
    String processingProfile;
    @Column(name = "processing_state", nullable = false)
    String processingState;
    @Column(name = "outside_venue", nullable = false)
    boolean outsideVenue;
    @Column(name = "duration_ms")
    Long durationMs;
    @Column(name = "moving_ms")
    Long movingMs;
    @Column(name = "distance_m")
    Long distanceM;
    @Column(name = "elevation_gain_m")
    Long elevationGainM;
    @Column(name = "altitude_source", nullable = false)
    String altitudeSource;
    @Column(name = "stop_count")
    Integer stopCount;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    String stops;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "paddock_trips", columnDefinition = "jsonb")
    String paddockTrips;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "gate_proposal", columnDefinition = "jsonb")
    String gateProposal;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    String pauses;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "track_context", columnDefinition = "jsonb")
    String trackContext;
    @Column(name = "previous_session_id")
    UUID previousSessionId;
    @Column(name = "next_session_id")
    UUID nextSessionId;
    @Column(name = "bbox_min_lat")
    Double bboxMinLat;
    @Column(name = "bbox_min_lon")
    Double bboxMinLon;
    @Column(name = "bbox_max_lat")
    Double bboxMaxLat;
    @Column(name = "bbox_max_lon")
    Double bboxMaxLon;
    @Column(name = "sector_count")
    Integer sectorCount;

    @Column(name = "motorbike_id", nullable = false)
    UUID motorbikeId;
    @Column(name = "motorbike_name", nullable = false)
    String motorbikeName;
    @Column(name = "motorbike_category")
    String motorbikeCategory;
    @Column(name = "motorbike_category_group")
    String motorbikeCategoryGroup;

    @Column(name = "started_at", nullable = false)
    Instant startedAt;
    @Column(name = "ended_at", nullable = false)
    Instant endedAt;
    @Column(name = "temperature_celsius")
    Integer temperatureCelsius;
    @Column(name = "track_condition")
    String trackCondition;
    @Column
    String notes;
    @Column(name = "time_zone", length = 64)
    String timeZone;

    @Column(name = "reversed_direction")
    Boolean reversedDirection;
    @Column(name = "best_lap_ms")
    Long bestLapMs;
    @Column(name = "ideal_lap_ms")
    Long idealLapMs;
    @Column(name = "valid_lap_count", nullable = false)
    int validLapCount;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "session_lap", joinColumns = @JoinColumn(name = "session_id"))
    @OrderBy("lapNumber")
    List<LapEmbeddable> laps = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;
    @Version
    Long version;
}
