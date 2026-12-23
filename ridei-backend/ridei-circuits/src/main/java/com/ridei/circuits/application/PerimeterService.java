package com.ridei.circuits.application;

import java.time.Clock;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.circuits.application.port.in.PreviewPerimeterUseCase;
import com.ridei.circuits.application.port.in.SetPerimeterUseCase;
import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.PerimeterImpact;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;
import com.ridei.circuits.domain.port.out.DomainEventPublisherPort;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/**
 * Perímetre d'un recinte (C§1.2, R85): vista prèvia de l'impacte i desar-lo. Les entrades del
 * registre (PERIMETER_CHANGED i una per efecte) les deixa el {@link VenueStore} a la mateixa
 * transacció.
 */
public class PerimeterService implements PreviewPerimeterUseCase, SetPerimeterUseCase {

    private final VenueStore store;
    private final Clock clock;

    public PerimeterService(VenueRepositoryPort repository, DomainEventPublisherPort eventPublisher, CatalogChangeLogPort changeLog, Clock clock) {
        this.store = new VenueStore(repository, eventPublisher, changeLog);
        this.clock = clock;
    }

    @Override
    public PerimeterImpact preview(VenueId venueId, GeoPolygon polygon) {
        return store.require(venueId).previewPerimeter(polygon);
    }

    @Override
    @Transactional
    public Venue setPerimeter(SetPerimeterCommand command) {
        store.lockChangeLog();
        Venue venue = store.require(command.venueId());
        venue.setPerimeter(command.polygon(), command.confirmPaddockArchive(), command.restore(), clock.instant());
        return store.save(venue);
    }
}
