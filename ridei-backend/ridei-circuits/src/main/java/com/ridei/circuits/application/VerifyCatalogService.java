package com.ridei.circuits.application;

import java.time.Clock;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.circuits.application.port.in.VerifyLayoutUseCase;
import com.ridei.circuits.application.port.in.VerifyTrackUseCase;
import com.ridei.circuits.application.port.in.VerifyVenueUseCase;
import com.ridei.circuits.domain.model.LayoutId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;
import com.ridei.circuits.domain.port.out.DomainEventPublisherPort;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/** Un admin marca como {@code VERIFIED} un venue, un track o un layout. */
public class VerifyCatalogService implements VerifyVenueUseCase, VerifyTrackUseCase, VerifyLayoutUseCase {

    private final VenueStore store;
    private final Clock clock;

    public VerifyCatalogService(VenueRepositoryPort repository, DomainEventPublisherPort eventPublisher, CatalogChangeLogPort changeLog, Clock clock) {
        this.store = new VenueStore(repository, eventPublisher, changeLog);
        this.clock = clock;
    }

    @Override
    @Transactional
    public Venue verify(VenueId venueId) {
        store.lockChangeLog();
        Venue venue = store.require(venueId);
        venue.verify(clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue verify(TrackId trackId) {
        store.lockChangeLog();
        Venue venue = store.requireOwnerOfTrack(trackId);
        venue.verifyTrack(trackId, clock.instant());
        return store.save(venue);
    }

    @Override
    @Transactional
    public Venue verify(LayoutId layoutId) {
        store.lockChangeLog();
        Venue venue = store.requireOwnerOfLayout(layoutId);
        venue.verifyLayout(layoutId, clock.instant());
        return store.save(venue);
    }
}
