package com.ridei.sessions.domain.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.ridei.sessions.domain.model.GateDiscard;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;

/**
 * Descarts de propostes de porta (R57):
 * <ul>
 *   <li>al pilot que l'ha descartada no se li proposa una porta a menys de {@code gateDiscardRadiusMeters}
 *       ⚙ durant {@code gateDiscardDays} ⚙, sigui quin sigui el motiu;</li>
 *   <li>quan {@code gateDiscardRiders} ⚙ pilots diferents l'han descartada amb "no és la sortida", no es
 *       proposa a ningú i va a la cua de revisió. Els "ara no" no compten.</li>
 * </ul>
 */
public final class GateDiscardPolicy {

    private GateDiscardPolicy() {}

    /** Les zones que les propostes per a {@code rider} han d'evitar (els centres de les portes descartades). */
    public static List<GeoPoint> excludedCenters(List<GateDiscard> trackDiscards, RiderId rider, Instant now, ProcessingSettings settings) {
        List<GeoPoint> centers = new ArrayList<>();
        trackDiscards.stream()
            .filter(d -> d.riderId().equals(rider) && d.isActive(now, settings))
            .map(GateDiscard::center)
            .forEach(centers::add);
        discardedForEveryone(trackDiscards, settings).stream().map(GateDiscard::center).forEach(centers::add);
        return centers;
    }

    /**
     * Descarts "no és la sortida" amb almenys {@code gateDiscardRiders} pilots diferents a menys de
     * {@code gateDiscardRadiusMeters}: un per zona, el més antic.
     */
    public static List<GateDiscard> discardedForEveryone(List<GateDiscard> trackDiscards, ProcessingSettings settings) {
        List<GateDiscard> notTheStart = trackDiscards.stream()
            .filter(d -> d.reason() == GateDiscardReason.NOT_THE_START)
            .sorted(java.util.Comparator.comparing(GateDiscard::discardedAt))
            .toList();
        List<GateDiscard> zones = new ArrayList<>();
        for (GateDiscard discard : notTheStart) {
            if (zones.stream().anyMatch(z -> distance(z.center(), discard.center()) < settings.gateDiscardRadiusMeters())) continue;
            Set<RiderId> riders = new LinkedHashSet<>();
            for (GateDiscard other : notTheStart) {
                if (distance(other.center(), discard.center()) < settings.gateDiscardRadiusMeters()) riders.add(other.riderId());
            }
            if (riders.size() >= settings.gateDiscardRiders()) zones.add(discard);
        }
        return zones;
    }

    /**
     * Descarts "no és la sortida" de la zona de {@code zone}, per ordre, i el moment en què la zona
     * ha arribat a {@code gateDiscardRiders} ⚙ pilots diferents (entra a la cua de revisió).
     */
    public record Zone(GateDiscard representative, int riderCount, Instant since) {}

    public static Zone zone(List<GateDiscard> trackDiscards, GateDiscard representative, ProcessingSettings settings) {
        Set<RiderId> riders = new LinkedHashSet<>();
        Instant since = null;
        for (GateDiscard other : trackDiscards.stream().filter(d -> d.reason() == GateDiscardReason.NOT_THE_START)
            .sorted(java.util.Comparator.comparing(GateDiscard::discardedAt)).toList()) {
            if (distance(other.center(), representative.center()) >= settings.gateDiscardRadiusMeters()) continue;
            if (riders.add(other.riderId()) && riders.size() == settings.gateDiscardRiders()) since = other.discardedAt();
        }
        return new Zone(representative, riders.size(), since);
    }

    private static double distance(GeoPoint a, GeoPoint b) {
        return PlanarProjection.around(a).toPlane(b).length();
    }
}
