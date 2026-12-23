package com.ridei.sessions.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.transaction.annotation.Transactional;

import com.ridei.sessions.application.port.in.ConsumeCatalogChangesUseCase;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.CatalogChange;
import com.ridei.sessions.domain.model.CatalogChangeType;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TraceBounds;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.CatalogChangeCursorPort;
import com.ridei.sessions.domain.port.out.CatalogChangesPort;
import com.ridei.sessions.domain.port.out.CatalogMergePort;
import com.ridei.sessions.domain.port.out.NoticeRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.service.UploadAssociation;

/**
 * Consum del registre de canvis del catàleg (C§1.4, taula "Què en fa sessions"), amb el token de
 * servei. Un lot per transacció, amb el cursor. Les sessions amb pista només s'encuen (mai es
 * processen dins del lot); les que no en tenen es processen ja amb el recinte ja llegit. Si
 * circuits no respon, l'excepció desfà el lot i el cursor no avança. Tractar una entrada dues
 * vegades dona el mateix resultat (§11 del funcional).
 */
public class CatalogChangesConsumer implements ConsumeCatalogChangesUseCase {

    static final int BATCH_SIZE = 500;
    private static final System.Logger LOG = System.getLogger(CatalogChangesConsumer.class.getName());

    private final CatalogChangesPort changes;
    private final CatalogChangeCursorPort cursor;
    private final SessionRepositoryPort sessions;
    private final TelemetryRepositoryPort telemetry;
    private final SiteCatalogPort serviceCatalog;
    private final CatalogMergePort merges;
    private final NoticeRepositoryPort notices;
    private final TrackReprocessor reprocessor;
    private final ProcessingSettings settings;
    private final Clock clock;

    public CatalogChangesConsumer(
        CatalogChangesPort changes, CatalogChangeCursorPort cursor, SessionRepositoryPort sessions, TelemetryRepositoryPort telemetry,
        SiteCatalogPort serviceCatalog, CatalogMergePort merges, NoticeRepositoryPort notices, TrackReprocessor reprocessor,
        ProcessingSettings settings, Clock clock
    ) {
        this.changes = changes;
        this.cursor = cursor;
        this.sessions = sessions;
        this.telemetry = telemetry;
        this.serviceCatalog = serviceCatalog;
        this.merges = merges;
        this.notices = notices;
        this.reprocessor = reprocessor;
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    @Transactional
    public int consumeBatch() {
        CatalogChangesPort.Batch batch = changes.read(cursor.lastSeq(), BATCH_SIZE);
        if (batch.changes().isEmpty()) return 0;
        for (CatalogChange change : batch.changes()) {
            try {
                apply(change);
            } catch (IllegalArgumentException | IllegalStateException e) {
                // Una entrada que el domini no accepta no pot bloquejar el registre per sempre.
                LOG.log(System.Logger.Level.ERROR, "Catalog change " + change.seq() + " (" + change.type() + ") skipped", e);
            }
        }
        cursor.save(batch.lastSeq());
        return batch.changes().size();
    }

    private void apply(CatalogChange change) {
        CatalogChangeType type = change.type();
        if (type.reprocessesTrack()) {
            if (change.trackId() != null) reprocessor.reprocessTrack(change.trackId());
            return;
        }
        switch (type) {
            case GATE_VERIFIED -> gateVerified(change.trackId());
            case GATE_PROPOSALS_CHANGED -> gateProposalsChanged(change.venueId(), change.trackId());
            case PADDOCK_CHANGED -> paddockChanged(change.venueId());
            case TRACK_AREA_CHANGED -> trackAreaChanged(change.venueId());
            case LAYOUT_CREATED -> layoutCreated(change.trackId(), change.layoutId());
            case LAYOUT_GEOMETRY_CHANGED -> layoutGeometryChanged(change.trackId(), change.layoutId());
            case LAYOUT_MERGED -> layoutMerged(change);
            case TRACK_MERGED -> trackMerged(change);
            case VENUE_MERGED -> venueMerged(change);
            case PERIMETER_CHANGED -> perimeterChanged(change.venueId());
            default -> { }
        }
    }

    // ── Porta ───────────────────────────────────────────────────────────────────────────

    /** R53, I6: no es torna a cronometrar. */
    private void gateVerified(TrackId track) {
        if (track == null) return;
        for (Session session : sessions.findByTrack(track)) {
            if (session.gateVerified()) sessions.save(session);
        }
    }

    /** R58: les sessions noves ja ho llegiran del catàleg; les desades actualitzen el context (cua de revisió). */
    private void gateProposalsChanged(VenueId venueId, TrackId trackId) {
        if (trackId == null) return;
        List<Session> affected = sessions.findByTrack(trackId).stream().filter(s -> s.processing().trackContext() != null).toList();
        if (affected.isEmpty()) return;
        SiteTrack track = site(venueId).flatMap(v -> v.track(trackId)).orElse(null);
        if (track == null) return;
        TrackContext context = new TrackContext(track.gate() != null, track.gateProposalsDisabled());
        for (Session session : affected) {
            if (session.updateTrackContext(context)) sessions.save(session);
        }
    }

    // ── Recinte ─────────────────────────────────────────────────────────────────────────

    /** R61: només les pistes {@code TRAIL_NETWORK}. */
    private void paddockChanged(VenueId venueId) {
        if (sessions.findByVenue(venueId).isEmpty()) return;
        SiteVenue venue = site(venueId).orElse(null);
        if (venue == null) return;
        for (SiteTrack track : venue.tracks()) {
            if (track.isTrailNetwork()) reprocessor.reprocessTrack(track.ref().id());
        }
    }

    /** R62 a les sessions del recinte sense pista fixada; el recinte es manté. */
    private void trackAreaChanged(VenueId venueId) {
        List<Session> affected = sessions.findByVenue(venueId).stream().filter(s -> !s.association().isFixed(FixedLevel.TRACK)).toList();
        if (affected.isEmpty()) return;
        SiteVenue venue = site(venueId).orElse(null);
        if (venue == null) return;
        for (Session session : affected) {
            Telemetry samples = telemetry.findBySessionId(session.id()).orElse(null);
            if (samples == null) continue;
            SessionAssociation current = session.association();
            UploadAssociation.Result result = UploadAssociation.resolve(
                UploadAssociation.Request.of(venueId, null, null, FixedLevel.VENUE), venue, List.of(venue), samples, session.pauses(),
                session.motorbike().categoryGroup(), settings);
            SessionAssociation updated = withFixedLevel(result.association(), current.fixedLevel());
            if (updated.equals(current)) continue;
            session.reassociate(updated);
            result.notice().ifPresent(notice -> notify(session, notice));
            reprocessor.enqueueOrProcess(session, venue);
        }
    }

    /**
     * R91: la marca de fora del recinte es recalcula a totes les sessions del recinte, i R13 es
     * torna a aplicar a les associacions automàtiques properes i a les sessions sense recinte que
     * toquen el perímetre nou. Les associacions fixades no es toquen (R89).
     */
    private void perimeterChanged(VenueId venueId) {
        SiteVenue venue = site(venueId).orElse(null);
        if (venue == null) return;
        Map<VenueId, SiteVenue> known = new HashMap<>();
        known.put(venue.id(), venue);
        Map<SessionId, Session> affected = new LinkedHashMap<>();
        for (Session session : sessions.findByVenue(venueId)) affected.put(session.id(), session);
        for (SiteVenue near : serviceCatalog.findNearby(venue.pin(), settings.venuePinRadiusMeters() / 1000)) {
            if (near.id().equals(venueId)) continue;
            known.put(near.id(), near);
            for (Session session : sessions.findByVenue(near.id())) {
                if (!session.association().isFixed(FixedLevel.VENUE)) affected.putIfAbsent(session.id(), session);
            }
        }
        if (venue.perimeter() != null) {
            for (Session session : sessions.findWithoutVenueIntersecting(TraceBounds.of(venue.perimeter()))) {
                affected.putIfAbsent(session.id(), session);
            }
        }
        for (Session session : affected.values()) {
            Telemetry samples = telemetry.findBySessionId(session.id()).orElse(null);
            if (samples == null) continue;
            SessionAssociation current = session.association();
            if (current.isFixed(FixedLevel.VENUE)) {
                // Fixada: només la marca de fora del recinte (R15), tornant-la a processar.
                reprocessor.enqueueOrProcess(session, venue);
                continue;
            }
            SiteVenue currentVenue = current.venue() == null ? null : known.get(current.venue().id());
            UploadAssociation.SearchArea area = UploadAssociation.searchArea(TraceBounds.of(samples), settings);
            List<SiteVenue> nearby = serviceCatalog.findNearby(area.center(), area.radiusKm());
            UploadAssociation.Result result = UploadAssociation.resolve(
                UploadAssociation.Request.of(current.venue() == null ? null : current.venue().id(),
                    current.track() == null ? null : current.track().id(), null, FixedLevel.NONE),
                currentVenue, nearby, samples, session.pauses(), session.motorbike().categoryGroup(), settings);
            SessionAssociation updated = result.association();
            if (updated.equals(current)) {
                if (current.venue() != null && current.venue().id().equals(venueId)) reprocessor.enqueueOrProcess(session, venue);
                continue;
            }
            session.reassociate(updated);
            if (current.venue() != null && updated.venue() == null && updated.status() == AssociationStatus.NO_VENUE) {
                notify(session, NoticeType.VENUE_LOST);
            } else {
                result.notice().ifPresent(type -> notify(session, type));
            }
            SiteVenue newVenue = updated.venue() == null ? null
                : nearby.stream().filter(v -> v.id().equals(updated.venue().id())).findFirst().orElse(known.get(updated.venue().id()));
            reprocessor.enqueueOrProcess(session, newVenue);
        }
    }

    // ── Traçats ─────────────────────────────────────────────────────────────────────────

    /** R93: pendents de traçat → pendents de triar-lo, amb un sol avís per pilot i traçat. */
    private void layoutCreated(TrackId trackId, LayoutId layoutId) {
        if (trackId == null || layoutId == null) return;
        Map<RiderId, List<SessionId>> byRider = new LinkedHashMap<>();
        for (Session session : sessions.findByTrack(trackId)) {
            if (!session.layoutsAvailable()) continue;
            sessions.save(session);
            byRider.computeIfAbsent(session.riderId(), r -> new ArrayList<>()).add(session.id());
        }
        byRider.forEach((rider, ids) -> {
            if (notices.findLayoutsAvailable(rider, layoutId).isEmpty()) {
                notices.save(Notice.layoutsAvailable(rider, layoutId, ids, clock.instant()));
            }
        });
    }

    /** R93: es tornen a cronometrar sense canviar de traçat. */
    private void layoutGeometryChanged(TrackId trackId, LayoutId layoutId) {
        if (trackId == null || layoutId == null) return;
        for (Session session : sessions.findByTrack(trackId)) {
            if (hasLayout(session, layoutId)) reprocessor.enqueueOrProcess(session, (SiteVenue) null);
        }
    }

    // ── Fusions (R89) ───────────────────────────────────────────────────────────────────

    private void layoutMerged(CatalogChange change) {
        if (change.target() == null || change.target().trackId() == null || change.target().layoutId() == null) return;
        merges.saveLayoutMerge(change.layoutId(), change.target().asMerge());
        List<Session> affected = sessions.findByTrack(change.trackId()).stream().filter(s -> hasLayout(s, change.layoutId())).toList();
        moveTo(affected, change.target(), s -> change.target().layoutId());
    }

    private void trackMerged(CatalogChange change) {
        if (change.target() == null || change.target().trackId() == null) return;
        merges.saveTrackMerge(change.trackId(), change.target().asMerge());
        moveTo(sessions.findByTrack(change.trackId()), change.target(), CatalogChangesConsumer::layoutIdOf);
    }

    private void venueMerged(CatalogChange change) {
        if (change.target() == null) return;
        moveTo(sessions.findByVenue(change.venueId()), change.target(), CatalogChangesConsumer::layoutIdOf);
    }

    /**
     * Les associacions passen a l'element que es queda amb el mateix nivell fixat; el que ja no hi
     * és es descarta com a la pujada (C§1.7, pas 0). Es reprocessen.
     */
    private void moveTo(List<Session> affected, CatalogChange.Target target, java.util.function.Function<Session, LayoutId> layoutOf) {
        if (affected.isEmpty()) return;
        SiteVenue venue = site(target.venueId()).orElse(null);
        for (Session session : affected) {
            SessionAssociation current = session.association();
            TrackId track = target.trackId() != null ? target.trackId() : current.track() == null ? null : current.track().id();
            Telemetry samples = telemetry.findBySessionId(session.id()).orElse(null);
            if (samples == null) continue;
            UploadAssociation.Result result = UploadAssociation.resolve(
                UploadAssociation.Request.of(target.venueId(), track, layoutOf.apply(session), current.fixedLevel()),
                venue, venue == null ? List.of() : List.of(venue), samples, session.pauses(), session.motorbike().categoryGroup(), settings);
            SessionAssociation updated = result.association();
            if (updated.equals(current)) continue;
            session.reassociate(updated);
            reprocessor.enqueueOrProcess(session, venue);
        }
    }

    // ── Utilitats ───────────────────────────────────────────────────────────────────────

    /** C§1.12: el backend ha deixat una tria pendent al pilot, o la sessió ha perdut el recinte. */
    private void notify(Session session, NoticeType type) {
        notices.save(Notice.of(session.riderId(), type, List.of(session.id()), clock.instant()));
    }

    private Optional<SiteVenue> site(VenueId venueId) {
        return venueId == null ? Optional.empty() : serviceCatalog.findSite(venueId);
    }

    private static boolean hasLayout(Session session, LayoutId layoutId) {
        return session.association().layout() != null && session.association().layout().id().equals(layoutId);
    }

    private static LayoutId layoutIdOf(Session session) {
        return session.association().layout() == null ? null : session.association().layout().id();
    }

    private static SessionAssociation withFixedLevel(SessionAssociation association, FixedLevel level) {
        FixedLevel kept = FixedLevel.lowest(association.fixedLevel(), level);
        return new SessionAssociation(association.status(), kept, association.venue(), association.track(), association.layout(),
            association.candidates(), association.suggestedPin());
    }
}
