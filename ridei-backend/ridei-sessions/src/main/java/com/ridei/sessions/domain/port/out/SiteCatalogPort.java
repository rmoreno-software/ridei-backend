package com.ridei.sessions.domain.port.out;

import java.util.List;
import java.util.Optional;

import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.VenueId;

/**
 * Catàleg de circuits ({@code ridei-circuits}) tal com el necessita el processament (C§1.1): pin,
 * perímetre, paddock, pistes amb àrea, porta i traçats. N'hi ha dos beans: amb el token del pilot i
 * amb el de servei (pla §0bis).
 */
public interface SiteCatalogPort {

    /**
     * Seguint les fusions de recintes.
     *
     * @return buit si el recinte no existeix
     * @throws com.ridei.sessions.domain.exception.ExternalServiceUnavailableException si circuits no respon
     */
    Optional<SiteVenue> findSite(VenueId venueId);

    /**
     * {@code GET /venues/nearby}: els recintes a {@code radiusKm} del centre (R13).
     *
     * @throws com.ridei.sessions.domain.exception.ExternalServiceUnavailableException si circuits no respon
     */
    List<SiteVenue> findNearby(GeoPoint center, double radiusKm);
}
