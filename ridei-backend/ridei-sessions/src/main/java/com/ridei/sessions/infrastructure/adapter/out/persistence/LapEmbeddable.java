package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
class LapEmbeddable {

    @Column(name = "lap_number", nullable = false)
    int lapNumber;
    /** {@code null} en una volta de xarxa sense inici fiable (R69). */
    @Column(name = "started_at")
    Instant startedAt;
    /** {@code null} en una volta de xarxa sense temps (R69). */
    @Column(name = "duration_ms")
    Long durationMs;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "sector_ms", nullable = false, columnDefinition = "bigint[]")
    Long[] sectorMs;
    @Column(name = "distance_m", nullable = false)
    double distanceM;
    @Column(nullable = false)
    String validity;
    /** {@code null} en vueltas cronometradas antes de V3, hasta que se rellenan al arrancar o se recalcula la sesión. */
    @Column(name = "min_speed_kmh")
    Double minSpeedKmh;
    @Column(name = "max_speed_kmh")
    Double maxSpeedKmh;
    /** {@code null} si el rango se calculó antes de V4 o la vuelta no tiene rango. */
    @Column(name = "has_stop")
    Boolean hasStop;
    @Column(name = "net_time_ms")
    Long netTimeMs;
    @Column
    String direction;
    @Column(name = "outside_perimeter")
    Boolean outsidePerimeter;
    @Column(name = "gate_status")
    String gateStatus;
    @Column(nullable = false)
    String source;
}
