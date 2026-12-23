package com.ridei.circuits.application;

import java.util.List;

import com.ridei.circuits.application.port.in.GetVenueDetailUseCase;
import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeEntry;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;
import com.ridei.circuits.domain.port.out.DomainEventPublisherPort;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/** Si el id está {@code MERGED} devuelve el venue canónico e indica que hubo redirección. */
public class GetVenueDetailService implements GetVenueDetailUseCase {

    private static final DomainEventPublisherPort NO_EVENTS = event -> {
        throw new IllegalStateException("Queries do not publish events");
    };

    private static final CatalogChangeLogPort NO_CHANGE_LOG = new CatalogChangeLogPort() {
        @Override
        public void lockChangeLog() {
            throw new IllegalStateException("Queries do not write the change log");
        }

        @Override
        public void append(List<CatalogChange> changes) {
            throw new IllegalStateException("Queries do not write the change log");
        }

        @Override
        public List<CatalogChangeEntry> read(long after, int limit) {
            throw new IllegalStateException("Not used by queries");
        }
    };

    private final VenueStore store;

    public GetVenueDetailService(VenueRepositoryPort repository) {
        this.store = new VenueStore(repository, NO_EVENTS, NO_CHANGE_LOG);
    }

    @Override
    public VenueDetail get(VenueId venueId) {
        return new VenueDetail(venueId, store.canonical(store.require(venueId)));
    }
}
