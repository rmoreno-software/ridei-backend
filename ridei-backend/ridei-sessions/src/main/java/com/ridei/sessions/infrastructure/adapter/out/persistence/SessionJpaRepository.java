package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface SessionJpaRepository extends JpaRepository<SessionJpaEntity, UUID> {

    List<SessionJpaEntity> findByRiderIdOrderByStartedAtDesc(UUID riderId);

    @Query("select distinct s.id from SessionJpaEntity s join s.laps l where l.maxSpeedKmh is null")
    List<UUID> findIdsWithLapsLackingSpeed();
}
