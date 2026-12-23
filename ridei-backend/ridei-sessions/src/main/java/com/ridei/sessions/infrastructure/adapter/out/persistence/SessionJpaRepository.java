package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface SessionJpaRepository extends JpaRepository<SessionJpaEntity, UUID> {

    List<SessionJpaEntity> findByRiderIdOrderByStartedAtDesc(UUID riderId);

    @Query("select distinct s.id from SessionJpaEntity s join s.laps l where l.maxSpeedKmh is null"
        + " and s.timingModel = 'LAYOUT' and s.layoutPath is not null")
    List<UUID> findIdsWithLapsLackingSpeed();

    @Query("select min(l.distanceM) from SessionJpaEntity s join s.laps l"
        + " where s.trackId = :trackId and s.timingModel = 'NETWORK' and l.validity = 'VALID'")
    Double findShortestValidNetworkLap(@org.springframework.data.repository.query.Param("trackId") UUID trackId);

    List<SessionJpaEntity> findByPreviousSessionId(UUID previousSessionId);

    List<SessionJpaEntity> findByTrackIdOrderByStartedAtAsc(UUID trackId);

    List<SessionJpaEntity> findByVenueIdOrderByStartedAtAsc(UUID venueId);

    @org.springframework.data.jpa.repository.Query("""
        select s from SessionJpaEntity s
        where s.venueId is null and s.fixedLevel = 'NONE'
          and s.bboxMinLat <= :maxLat and s.bboxMaxLat >= :minLat
          and s.bboxMinLon <= :maxLon and s.bboxMaxLon >= :minLon
        order by s.startedAt""")
    List<SessionJpaEntity> findWithoutVenueIntersecting(
        @org.springframework.data.repository.query.Param("minLat") double minLat,
        @org.springframework.data.repository.query.Param("minLon") double minLon,
        @org.springframework.data.repository.query.Param("maxLat") double maxLat,
        @org.springframework.data.repository.query.Param("maxLon") double maxLon);

    @org.springframework.data.jpa.repository.Query("select s.id from SessionJpaEntity s where s.trackId is null and s.layoutId is not null")
    List<UUID> findIdsLackingTrackRef();
}
