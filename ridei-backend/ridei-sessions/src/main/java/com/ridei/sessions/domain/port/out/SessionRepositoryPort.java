package com.ridei.sessions.domain.port.out;

import java.util.List;
import java.util.Optional;

import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.TrackId;

public interface SessionRepositoryPort {

    void save(Session session);

    Optional<Session> findById(SessionId id);

    /** Todas las sesiones del piloto, de la más reciente a la más antigua. */
    List<Session> findByRider(RiderId riderId);

    void delete(SessionId id);

    /** Sesiones con alguna vuelta sin velocidad (guardadas antes de calcularla). */
    List<SessionId> findIdsWithLapsLackingSpeed();

    /** Volta {@code VALID} de xarxa més curta de la pista, en metres; buit si no n'hi ha cap (R26). */
    Optional<Double> shortestValidNetworkLapMeters(TrackId trackId);

    /** Sessions que continuen {@code previous} (R63): les que hi apunten com a anterior. */
    List<Session> findByPreviousSession(SessionId previous);

    /** Totes les sessions de la pista, en ordre de gravació. */
    List<Session> findByTrack(TrackId trackId);

    /** Sessions associades al recinte, en ordre de gravació. */
    List<Session> findByVenue(VenueId venueId);

    /**
     * Sessions sense recinte i sense res fixat (sense recinte o empat), amb el requadre de la traça
     * dins de {@code area} o tallant-lo (R91).
     */
    List<Session> findWithoutVenueIntersecting(TraceBounds area);

    /** Sessions anteriors a la feature amb traçat però sense la pista resolta (D10). */
    List<SessionId> findLackingTrackRef();
}
