package com.ridei.circuits.application;

import java.time.Clock;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.circuits.application.port.in.CreateRiderGateUseCase;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;
import com.ridei.circuits.domain.port.out.DomainEventPublisherPort;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/**
 * Porta proposada per un pilot (C§1.6, R8): {@code PENDING_REVIEW}. La crida sessions amb el
 * token de servei després de decidir el sentit (R88). No és idempotent: la segona crida respon
 * 409 {@code GATE_ALREADY_EXISTS} (R6).
 */
public class CreateRiderGateService implements CreateRiderGateUseCase {

    private final VenueStore store;
    private final Clock clock;

    public CreateRiderGateService(VenueRepositoryPort repository, DomainEventPublisherPort eventPublisher, CatalogChangeLogPort changeLog, Clock clock) {
        this.store = new VenueStore(repository, eventPublisher, changeLog);
        this.clock = clock;
    }

    @Override
    @Transactional
    public Venue createRiderGate(CreateRiderGateCommand command) {
        store.lockChangeLog();
        Venue venue = store.require(command.venueId());
        venue.createRiderGate(command.trackId(), command.line(), clock.instant());
        return store.save(venue);
    }
}
