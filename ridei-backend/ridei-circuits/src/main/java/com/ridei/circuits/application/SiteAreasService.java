package com.ridei.circuits.application;

import java.time.Clock;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.circuits.application.port.in.RemovePaddockUseCase;
import com.ridei.circuits.application.port.in.RemoveTrackAreaUseCase;
import com.ridei.circuits.application.port.in.SetPaddockUseCase;
import com.ridei.circuits.application.port.in.SetTrackAreaUseCase;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;
import com.ridei.circuits.domain.port.out.DomainEventPublisherPort;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/** Paddock del recinte (R5) i àrees de pista (R56), sempre dins del perímetre (C§1.2). */
public class SiteAreasService implements SetPaddockUseCase, RemovePaddockUseCase, SetTrackAreaUseCase, RemoveTrackAreaUseCase {

    private final VenueStore store;
    private final Clock clock;

    public SiteAreasService(VenueRepositoryPort repository, DomainEventPublisherPort eventPublisher, CatalogChangeLogPort changeLog, Clock clock) {
        this.store = new VenueStore(repository, eventPublisher, changeLog);
        this.clock = clock;
    }

    @Override
    @Transactional
    public Venue setPaddock(SetPaddockCommand command) {
        store.lockChangeLog();
        Venue venue = store.require(command.venueId());
        venue.setPaddock(command.polygon(), clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue removePaddock(VenueId venueId) {
        store.lockChangeLog();
        Venue venue = store.require(venueId);
        venue.removePaddock(clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue setTrackArea(SetTrackAreaCommand command) {
        store.lockChangeLog();
        Venue venue = store.require(command.venueId());
        venue.setTrackArea(command.trackId(), command.polygon(), clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue removeTrackArea(VenueId venueId, TrackId trackId) {
        store.lockChangeLog();
        Venue venue = store.require(venueId);
        venue.removeTrackArea(trackId, clock.instant());
        return store.save(venue);
    }
}
