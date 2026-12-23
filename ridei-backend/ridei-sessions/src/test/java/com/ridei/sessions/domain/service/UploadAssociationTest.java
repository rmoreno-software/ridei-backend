package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.MoiaFixture.Altitude;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;

class UploadAssociationTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();
    private static final Telemetry MOIA_RIDE = Telemetry.recorded(MoiaFixture.session(Altitude.NONE));

    private static final TrackRef CORRIOLS = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000001"), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);
    private static final TrackRef MX = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000002"), "Motocròs", "MOTOCROSS", TrackType.CLOSED_CIRCUIT);
    private static final TrackRef KARTING = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000003"), "Karting", "SUPERMOTO", TrackType.CLOSED_CIRCUIT);
    private static final LayoutId GP = LayoutId.of("30000000-0000-4000-8000-000000000001");
    private static final LayoutId NACIONAL = LayoutId.of("30000000-0000-4000-8000-000000000002");

    private static SiteVenue venue(String id, String name, GeoPoint pin, Polygon perimeter, SiteTrack... tracks) {
        return new SiteVenue(new VenueRef(VenueId.of(id), name), pin, perimeter, null, List.of(tracks));
    }

    private static final SiteVenue MOIA = venue("10000000-0000-4000-8000-000000000001", "Enduro Moià", MoiaFixture.ORIGIN,
        Polygon.of(MoiaFixture.PERIMETER), new SiteTrack(CORRIOLS, null, null, false, List.of()));
    /** Mateix lloc que Moià, però un circuit tancat amb el GP (per defecte) i el Nacional. */
    private static final SiteVenue CIRCUIT = venue("10000000-0000-4000-8000-000000000002", "Circuit", MoiaFixture.ORIGIN,
        Polygon.of(MoiaFixture.PERIMETER), new SiteTrack(MX, null, null, false, List.of(
            new SiteLayout(GP, "GP", true, null), new SiteLayout(NACIONAL, "Nacional", false, null))));
    private static final SiteVenue NO_LAYOUTS = venue("10000000-0000-4000-8000-000000000003", "Pista nova", MoiaFixture.ORIGIN,
        Polygon.of(MoiaFixture.PERIMETER), new SiteTrack(MX, null, null, false, List.of()));
    private static final SiteVenue TWO_TRACKS = venue("10000000-0000-4000-8000-000000000004", "Dues pistes", MoiaFixture.ORIGIN,
        Polygon.of(MoiaFixture.PERIMETER), new SiteTrack(MX, null, null, false, List.of()), new SiteTrack(KARTING, null, null, false, List.of()));
    private static final SiteVenue FAR = venue("10000000-0000-4000-8000-000000000005", "Lluny", MoiaFixture.at(40_000, 0), null,
        new SiteTrack(KARTING, null, null, false, List.of()));

    private static UploadAssociation.Result resolve(UploadAssociation.Request request, SiteVenue requested, SiteVenue... nearby) {
        return UploadAssociation.resolve(request, requested, List.of(nearby), MOIA_RIDE, List.of(), "OFF_ROAD", SETTINGS);
    }

    private static UploadAssociation.Request request(SiteVenue venue, TrackRef track, LayoutId layout, FixedLevel fixed) {
        return UploadAssociation.Request.of(venue != null ? venue.id() : null, track != null ? track.id() : null, layout, fixed);
    }

    @Test
    @DisplayName("END-16 f — circuit tancat amb traçats, gravant sense mirar: pendent de triar traçat, sense el per defecte, i avís")
    void closedCircuitWithoutLayout() {
        UploadAssociation.Result result = resolve(request(CIRCUIT, MX, null, null), CIRCUIT, CIRCUIT);

        assertThat(result.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
        assertThat(result.association().track()).isEqualTo(MX);
        assertThat(result.association().layout()).isNull();
        assertThat(result.notice()).contains(NoticeType.LAYOUT_CHOICE_NEEDED);
    }

    @Test
    @DisplayName("END-94 — circuit tancat sense cap traçat: pendent de traçat, sense avís")
    void closedCircuitWithNoLayouts() {
        UploadAssociation.Result result = resolve(request(NO_LAYOUTS, MX, null, null), NO_LAYOUTS, NO_LAYOUTS);

        assertThat(result.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT);
        assertThat(result.notice()).isEmpty();
    }

    @Test
    @DisplayName("C§1.7 — app antiga (recinte i traçat, sense pista ni fixedLevel): la pista surt del traçat i tot queda fixat")
    void oldApp() {
        UploadAssociation.Result result = resolve(request(CIRCUIT, null, NACIONAL, null), CIRCUIT, CIRCUIT);

        assertThat(result.association().status()).isEqualTo(AssociationStatus.ASSOCIATED);
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(result.association().track()).isEqualTo(MX);
        assertThat(result.association().layout().id()).isEqualTo(NACIONAL);
        assertThat(result.association().layout().timeable()).isFalse();
        assertThat(result.notice()).isEmpty();
    }

    @Test
    @DisplayName("END-75 a — sense recinte, dins d'un recinte amb dues pistes sense àrees: s'associa al recinte, pendent de triar pista, amb avís")
    void pendingTrack() {
        UploadAssociation.Result result = resolve(request(null, null, null, null), null, TWO_TRACKS, FAR);

        assertThat(result.association().status()).isEqualTo(AssociationStatus.PENDING_TRACK);
        assertThat(result.association().venue().id()).isEqualTo(TWO_TRACKS.id());
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.NONE);
        assertThat(result.notice()).contains(NoticeType.TRACK_CHOICE_NEEDED);
    }

    @Test
    @DisplayName("END-75 b i END-16 c — cap recinte arriba al 50 %: sense recinte, amb un pin suggerit")
    void noVenue() {
        UploadAssociation.Result result = resolve(request(null, null, null, null), null, FAR);

        assertThat(result.association().status()).isEqualTo(AssociationStatus.NO_VENUE);
        assertThat(result.association().suggestedPin()).isNotNull();
        assertThat(result.notice()).isEmpty();
    }

    @Test
    @DisplayName("END-18 i END-16 a — sense recinte enviat, a dins d'un recinte amb una sola pista: s'hi associa sol")
    void automatic() {
        UploadAssociation.Result result = resolve(request(null, null, null, null), null, MOIA, FAR);

        assertThat(result.association().status()).isEqualTo(AssociationStatus.ASSOCIATED);
        assertThat(result.association().track()).isEqualTo(CORRIOLS);
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.NONE);
    }

    @Test
    @DisplayName("R13 — recinte agafat sense mirar i equivocat: la traça sencera el canvia i la pista enviada es descarta")
    void wrongVenueCorrected() {
        UploadAssociation.Result result = resolve(request(FAR, KARTING, null, FixedLevel.NONE), FAR, MOIA, FAR);

        assertThat(result.association().venue().id()).isEqualTo(MOIA.id());
        assertThat(result.association().track()).isEqualTo(CORRIOLS);
    }

    @Test
    @DisplayName("R89 — recinte fixat pel pilot: no es comprova amb la traça, encara que la traça sigui en un altre recinte")
    void fixedVenueIsKept() {
        UploadAssociation.Result result = resolve(request(FAR, null, null, FixedLevel.VENUE), FAR, MOIA, FAR);

        assertThat(result.association().venue().id()).isEqualTo(FAR.id());
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.VENUE);
        assertThat(result.association().track()).isEqualTo(KARTING);
    }

    @Test
    @DisplayName("C§1.7 pas 0 — el traçat fixat ja no existeix: es descarta, el fixedLevel baixa a TRACK i queda pendent de triar traçat")
    void layoutGone() {
        LayoutId gone = LayoutId.of("30000000-0000-4000-8000-000000000099");
        UploadAssociation.Result result = resolve(request(CIRCUIT, MX, gone, FixedLevel.LAYOUT), CIRCUIT, CIRCUIT);

        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
        assertThat(result.association().status()).isEqualTo(AssociationStatus.PENDING_LAYOUT_CHOICE);
    }

    @Test
    @DisplayName("C§1.7 pas 0 — el recinte ja no existeix: tot es descarta, fixedLevel NONE, i s'associa amb la traça")
    void venueGone() {
        UploadAssociation.Result result = resolve(
            UploadAssociation.Request.of(VenueId.of("10000000-0000-4000-8000-000000000099"), MX.id(), null, FixedLevel.TRACK), null, MOIA);

        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.NONE);
        assertThat(result.association().venue().id()).isEqualTo(MOIA.id());
    }

    @Test
    @DisplayName("C§1.7 — en una pista TRAIL_NETWORK el traçat s'ignora: el fixedLevel LAYOUT baixa a TRACK")
    void layoutIgnoredInTrailNetwork() {
        UploadAssociation.Result result = resolve(request(MOIA, CORRIOLS, GP, FixedLevel.LAYOUT), MOIA, MOIA);

        assertThat(result.association().status()).isEqualTo(AssociationStatus.ASSOCIATED);
        assertThat(result.association().layout()).isNull();
        assertThat(result.association().fixedLevel()).isEqualTo(FixedLevel.TRACK);
    }

    @Test
    @DisplayName("C§1.7 — fixedLevel incoherent amb els ids enviats: 400")
    void incoherentFixedLevel() {
        VenueId venue = MOIA.id();
        assertThatThrownBy(() -> UploadAssociation.Request.of(venue, CORRIOLS.id(), GP, FixedLevel.TRACK)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UploadAssociation.Request.of(null, null, null, FixedLevel.VENUE)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UploadAssociation.Request.of(venue, null, null, FixedLevel.TRACK)).isInstanceOf(IllegalArgumentException.class);
        assertThat(UploadAssociation.Request.of(venue, null, GP, null).fixedLevel()).isEqualTo(FixedLevel.LAYOUT);
        assertThat(UploadAssociation.Request.of(venue, CORRIOLS.id(), null, null).fixedLevel()).isEqualTo(FixedLevel.NONE);
    }
}
