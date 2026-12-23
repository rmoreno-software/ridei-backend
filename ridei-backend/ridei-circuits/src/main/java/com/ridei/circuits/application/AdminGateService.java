package com.ridei.circuits.application;

import java.time.Clock;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.circuits.application.port.in.DeleteGateUseCase;
import com.ridei.circuits.application.port.in.FlipGateUseCase;
import com.ridei.circuits.application.port.in.PlaceGateUseCase;
import com.ridei.circuits.application.port.in.SetGateProposalsUseCase;
import com.ridei.circuits.application.port.in.VerifyGateUseCase;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;
import com.ridei.circuits.domain.port.out.DomainEventPublisherPort;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/**
 * Porta d'una pista {@code TRAIL_NETWORK} des de l'administració (C§1.2): crear o moure
 * ({@code VERIFIED}, R59), validar, girar, esborrar (R60) i activar o desactivar les propostes.
 */
public class AdminGateService implements PlaceGateUseCase, VerifyGateUseCase, FlipGateUseCase, DeleteGateUseCase, SetGateProposalsUseCase {

    private final VenueStore store;
    private final Clock clock;

    public AdminGateService(VenueRepositoryPort repository, DomainEventPublisherPort eventPublisher, CatalogChangeLogPort changeLog, Clock clock) {
        this.store = new VenueStore(repository, eventPublisher, changeLog);
        this.clock = clock;
    }

    @Override
    @Transactional
    public Venue placeGate(PlaceGateCommand command) {
        store.lockChangeLog();
        Venue venue = store.require(command.venueId());
        venue.placeGate(command.trackId(), command.line(), clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue verifyGate(VenueId venueId, TrackId trackId) {
        store.lockChangeLog();
        Venue venue = store.require(venueId);
        venue.verifyGate(trackId, clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue flipGate(VenueId venueId, TrackId trackId) {
        store.lockChangeLog();
        Venue venue = store.require(venueId);
        venue.flipGate(trackId, clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue deleteGate(DeleteGateCommand command) {
        store.lockChangeLog();
        Venue venue = store.require(command.venueId());
        venue.deleteGate(command.trackId(), command.disableProposals(), clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue setGateProposals(SetGateProposalsCommand command) {
        store.lockChangeLog();
        Venue venue = store.require(command.venueId());
        venue.setGateProposalsDisabled(command.trackId(), command.disabled(), clock.instant());
        return store.save(venue);
    }
}
