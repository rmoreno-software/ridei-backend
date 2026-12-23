package com.ridei.circuits.application;

import java.util.List;
import java.util.Optional;

import com.ridei.circuits.domain.event.DomainEvent;
import com.ridei.circuits.domain.exception.LayoutNotFoundException;
import com.ridei.circuits.domain.exception.TrackNotFoundException;
import com.ridei.circuits.domain.exception.VenueNotFoundException;
import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.LayoutId;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.domain.port.out.CatalogChangeLogPort;
import com.ridei.circuits.domain.port.out.DomainEventPublisherPort;
import com.ridei.circuits.domain.port.out.VenueRepositoryPort;

/**
 * Acceso a agregados compartido por los casos de uso: cargar (o 404), resolver el canónico
 * de un venue fusionado, y guardar publicando después los eventos registrados.
 *
 * <p>Al guardar, los eventos con tipo en C§1.4 se escriben en el registro de cambios del
 * catálogo <b>en la misma transacción</b>. Los casos de uso de escritura llaman a
 * {@link #lockChangeLog()} antes de cargar nada (plan D2).
 */
final class VenueStore {

    /** Protección frente a ciclos en {@code mergedInto}; una cadena real nunca debería ser tan larga. */
    static final int MAX_MERGE_HOPS = 10;

    private final VenueRepositoryPort repository;
    private final DomainEventPublisherPort eventPublisher;
    private final CatalogChangeLogPort changeLog;

    VenueStore(VenueRepositoryPort repository, DomainEventPublisherPort eventPublisher, CatalogChangeLogPort changeLog) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
        this.changeLog = changeLog;
    }

    /** Plan D2: primero el lock del registro y después las filas, para no interbloquearse. */
    void lockChangeLog() {
        changeLog.lockChangeLog();
    }

    Venue require(VenueId id) {
        return repository.findById(id).orElseThrow(() -> new VenueNotFoundException(id));
    }

    Venue requireOwnerOfTrack(TrackId trackId) {
        return repository.findByTrackId(trackId).orElseThrow(() -> new TrackNotFoundException(trackId));
    }

    Venue requireOwnerOfLayout(LayoutId layoutId) {
        return repository.findByLayoutId(layoutId).orElseThrow(() -> new LayoutNotFoundException(layoutId));
    }

    /** Sigue {@code mergedInto} hasta el venue activo. */
    Venue canonical(Venue venue) {
        Venue current = venue;
        for (int hop = 0; !current.isActive(); hop++) {
            if (hop == MAX_MERGE_HOPS) throw new IllegalStateException("Merge chain too long from venue " + venue.getId());
            current = require(current.getMergedInto());
        }
        return current;
    }

    /** Guarda el agregado y, si lo acepta la base de datos, publica sus eventos pendientes. */
    Venue save(Venue venue) {
        List<DomainEvent> events = venue.pullDomainEvents();
        Venue saved = repository.save(venue);
        List<CatalogChange> changes = events.stream().map(CatalogChange::from).flatMap(Optional::stream).toList();
        if (!changes.isEmpty()) changeLog.append(changes);
        eventPublisher.publishAll(events);
        return saved;
    }
}
