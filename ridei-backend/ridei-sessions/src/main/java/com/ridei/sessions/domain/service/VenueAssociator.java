package com.ridei.sessions.domain.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.PlanarProjection;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Associació automàtica d'una sessió amb un recinte i una pista (R13, R15, R62; pla §0.8).
 *
 * <p>Tot es mesura en <b>temps en moviment</b>: cada tram entre dues mostres consecutives pesa el
 * seu temps, i no compta si el seu instant central cau dins d'una parada. El lloc del tram és el
 * punt mig de les dues mostres.
 *
 * <ul>
 *   <li>R13: primer els recintes amb perímetre que en contenen ≥ {@code venueMinShare}; si no n'hi
 *       ha cap, els sense perímetre amb ≥ {@code venueMinShare} a ≤ {@code venuePinRadiusMeters}
 *       del pin. Dins del grup guanya el de més percentatge; un empat exacte (arrodonit a 0,1 %)
 *       és {@code VENUE_TIE}.</li>
 *   <li>R62: les pistes candidates són les que no tenen àrea o en tenen una que conté part del
 *       temps en moviment. Una sola → aquella. Si no, l'àrea amb ≥ {@code venueMinShare}. Si no,
 *       {@code PENDING_TRACK}.</li>
 *   <li>R15: fora del recinte si el temps fora del perímetre és <b>més</b> de
 *       {@code outsideVenueShare}.</li>
 *   <li>Sense recinte, el pin suggerit és el centre de masses (per temps) del moviment.</li>
 * </ul>
 */
public final class VenueAssociator {

    private static final double EPSILON_METERS = 1e-6;

    private VenueAssociator() {}

    /**
     * @param venue  {@code null} sense recinte o en empat
     * @param track  {@code null} si no s'ha pogut decidir (o sense recinte)
     * @param tied   els recintes empatats ({@code VENUE_TIE})
     * @param suggestedPin només amb {@code NO_VENUE}
     */
    public record Outcome(AssociationStatus status, SiteVenue venue, SiteTrack track, List<SiteVenue> tied, GeoPoint suggestedPin) {}

    /** Trams en moviment: punt mig i durada. */
    record Moving(GeoPoint at, long millis) {}

    public static Outcome associate(List<TelemetrySample> samples, List<StopInterval> stops, List<SiteVenue> nearby, ProcessingSettings settings) {
        List<Moving> moving = moving(samples, stops);
        long total = moving.stream().mapToLong(Moving::millis).sum();
        if (total == 0) return new Outcome(AssociationStatus.NO_VENUE, null, null, List.of(), suggestedPin(samples, moving));

        List<SiteVenue> withPerimeter = nearby.stream().filter(v -> v.perimeter() != null).toList();
        List<SiteVenue> withoutPerimeter = nearby.stream().filter(v -> v.perimeter() == null).toList();
        for (List<SiteVenue> group : List.of(withPerimeter, withoutPerimeter)) {
            record Share(SiteVenue venue, long millis) {}
            List<Share> qualifying = new ArrayList<>();
            for (SiteVenue venue : group) {
                long inside = millisWhere(moving, insideVenue(venue, settings));
                if (inside * 1.0 >= settings.venueMinShare() * total) qualifying.add(new Share(venue, inside));
            }
            if (qualifying.isEmpty()) continue;
            qualifying.sort(Comparator.comparingLong(Share::millis).reversed());
            long bestPermille = Math.round(1000.0 * qualifying.get(0).millis() / total);
            List<SiteVenue> tied = qualifying.stream()
                .filter(s -> Math.round(1000.0 * s.millis() / total) == bestPermille)
                .map(Share::venue).toList();
            if (tied.size() > 1) return new Outcome(AssociationStatus.VENUE_TIE, null, null, tied, null);
            SiteVenue venue = tied.get(0);
            SiteTrack track = chooseTrack(moving, total, venue, settings);
            return new Outcome(track != null ? AssociationStatus.ASSOCIATED : AssociationStatus.PENDING_TRACK, venue, track, List.of(), null);
        }
        return new Outcome(AssociationStatus.NO_VENUE, null, null, List.of(), suggestedPin(samples, moving));
    }

    /** R62 per a un recinte ja decidit; {@code null} si no es pot decidir. */
    public static SiteTrack chooseTrack(List<TelemetrySample> samples, List<StopInterval> stops, SiteVenue venue, ProcessingSettings settings) {
        List<Moving> moving = moving(samples, stops);
        return chooseTrack(moving, moving.stream().mapToLong(Moving::millis).sum(), venue, settings);
    }

    /** R15: més de {@code outsideVenueShare} del temps en moviment fora del perímetre. Sense perímetre, mai. */
    public static boolean outsideVenue(List<TelemetrySample> samples, List<StopInterval> stops, SiteVenue venue, ProcessingSettings settings) {
        if (venue == null || venue.perimeter() == null) return false;
        List<Moving> moving = moving(samples, stops);
        long total = moving.stream().mapToLong(Moving::millis).sum();
        if (total == 0) return false;
        long outside = millisWhere(moving, m -> !venue.perimeter().contains(m.at()));
        return outside * 1.0 > settings.outsideVenueShare() * total;
    }

    private static SiteTrack chooseTrack(List<Moving> moving, long total, SiteVenue venue, ProcessingSettings settings) {
        List<SiteTrack> candidates = venue.tracks().stream()
            .filter(t -> t.area() == null || millisWhere(moving, m -> t.area().contains(m.at())) > 0)
            .toList();
        if (candidates.size() == 1) return candidates.get(0);
        if (total == 0) return null;
        SiteTrack best = null;
        long bestMillis = -1;
        boolean tie = false;
        for (SiteTrack track : candidates) {
            if (track.area() == null) continue;
            long inside = millisWhere(moving, m -> track.area().contains(m.at()));
            if (inside * 1.0 < settings.venueMinShare() * total) continue;
            if (inside > bestMillis) {
                best = track;
                bestMillis = inside;
                tie = false;
            } else if (inside == bestMillis) {
                tie = true;
            }
        }
        return tie ? null : best;
    }

    private static Predicate<Moving> insideVenue(SiteVenue venue, ProcessingSettings settings) {
        if (venue.perimeter() != null) return m -> venue.perimeter().contains(m.at());
        PlanarProjection projection = PlanarProjection.around(venue.pin());
        return m -> projection.toPlane(m.at()).length() <= settings.venuePinRadiusMeters() + EPSILON_METERS;
    }

    private static long millisWhere(List<Moving> moving, Predicate<Moving> where) {
        return moving.stream().filter(where).mapToLong(Moving::millis).sum();
    }

    static List<Moving> moving(List<TelemetrySample> samples, List<StopInterval> stops) {
        List<Moving> moving = new ArrayList<>();
        for (int i = 1; i < samples.size(); i++) {
            TelemetrySample a = samples.get(i - 1);
            TelemetrySample b = samples.get(i);
            long dt = b.timeMillis() - a.timeMillis();
            long middle = a.timeMillis() + dt / 2;
            if (dt <= 0 || stops.stream().anyMatch(s -> s.contains(middle))) continue;
            moving.add(new Moving(GeoPoint.of((a.position().latitude() + b.position().latitude()) / 2,
                (a.position().longitude() + b.position().longitude()) / 2), dt));
        }
        return moving;
    }

    private static GeoPoint suggestedPin(List<TelemetrySample> samples, List<Moving> moving) {
        if (moving.isEmpty()) return samples.isEmpty() ? null : OffRoadStopDetector.centroidOf(samples);
        double lat = 0, lon = 0, weight = 0;
        for (Moving m : moving) {
            lat += m.at().latitude() * m.millis();
            lon += m.at().longitude() * m.millis();
            weight += m.millis();
        }
        return GeoPoint.of(lat / weight, lon / weight);
    }
}
