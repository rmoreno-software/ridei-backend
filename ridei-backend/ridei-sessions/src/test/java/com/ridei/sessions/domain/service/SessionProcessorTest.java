package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.CalafatFixture;
import com.ridei.sessions.domain.MoiaFixture;
import com.ridei.sessions.domain.MoiaFixture.Altitude;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.AssociatedLayout;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.LapSource;
import com.ridei.sessions.domain.model.Polygon;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SiteVenue;
import com.ridei.sessions.domain.model.SiteVenue.SiteGate;
import com.ridei.sessions.domain.model.SiteVenue.SiteLayout;
import com.ridei.sessions.domain.model.SiteVenue.SiteTrack;
import com.ridei.sessions.domain.model.Telemetry;
import com.ridei.sessions.domain.model.TelemetrySample;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;

class SessionProcessorTest {

    private static final ProcessingSettings SETTINGS = ProcessingSettings.defaults();
    private static final VenueRef MOIA = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000001"), "Enduro Moià");
    private static final TrackRef CORRIOLS = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000001"), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);
    private static final UUID GATE_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final SiteGate GATE = new SiteGate(GATE_ID, Gate.of(MoiaFixture.GATE_LEFT, MoiaFixture.GATE_RIGHT), GateStatus.VERIFIED);

    private static final VenueRef CALAFAT = new VenueRef(CalafatFixture.LAYOUT.venueId(), CalafatFixture.LAYOUT.venueName());
    private static final TrackRef VELOCIDAD = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000009"), "Velocidad", "ROAD_RACING", TrackType.CLOSED_CIRCUIT);

    private static SiteVenue moia(SiteGate gate, boolean proposalsDisabled) {
        return new SiteVenue(MOIA, MoiaFixture.ORIGIN, Polygon.of(MoiaFixture.PERIMETER), Polygon.of(MoiaFixture.PADDOCK),
            List.of(new SiteTrack(CORRIOLS, null, gate, proposalsDisabled, List.of())));
    }

    private static SessionAssociation atCorriols() {
        return new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.NONE, MOIA, CORRIOLS, null, List.of(), null);
    }

    private static SessionProcessor.Result process(List<TelemetrySample> raw, SessionAssociation association, String group, SiteVenue venue) {
        return SessionProcessor.process(new SessionProcessor.Input(
            Telemetry.recorded(raw), List.of(), null, association, group, venue, List.of(), null, SETTINGS));
    }

    @Test
    @DisplayName("END-42 — xarxa amb porta: cada volta porta origen, parada, fora del perímetre i estat de la porta; parades amb inPaddock")
    void networkWithGate() {
        SessionProcessor.Result result = process(MoiaFixture.session(), atCorriols(), "OFF_ROAD", moia(GATE, false));

        assertThat(result.processing().timingModel()).isEqualTo(TimingModel.NETWORK);
        assertThat(result.processing().profile()).isEqualTo(ProcessingProfile.OFF_ROAD);
        assertThat(result.processing().state()).isEqualTo(ProcessingState.PROCESSED);
        assertThat(result.layout()).isNull();
        assertThat(result.timing().laps()).hasSize(3).allSatisfy(lap -> {
            assertThat(lap.source()).isEqualTo(LapSource.GPS);
            assertThat(lap.hasStop()).isNotNull();
            assertThat(lap.outsidePerimeter()).isFalse();
            assertThat(lap.gateStatus()).isEqualTo(GateStatus.VERIFIED);
        });
        assertThat(result.processing().stops()).isNotEmpty().allSatisfy(stop -> assertThat(stop.inPaddock()).isNotNull());
        assertThat(result.processing().stops()).anySatisfy(stop -> assertThat(stop.inPaddock()).isTrue());
        assertThat(result.processing().paddockTrips()).hasSize(1);
        assertThat(result.processing().metrics()).isNotNull();
        assertThat(result.processing().metrics().altitudeSource()).isEqualTo(AltitudeSource.BAROMETER);
        assertThat(result.processing().outsideVenue()).isFalse();
        assertThat(result.processing().gateProposal()).isNull();
        assertThat(result.processing().trackContext().hasGate()).isTrue();
        assertThat(result.gateId()).isEqualTo(GATE_ID);
        assertThat(result.gateCrossings()).hasSizeGreaterThanOrEqualTo(4);
    }

    @Test
    @DisplayName("END-10 — xarxa sense porta: sense voltes, amb proposta de porta; END-87 a i C§1.8 — amb les propostes desactivades, sense proposta")
    void networkWithoutGate() {
        SessionProcessor.Result result = process(MoiaFixture.session(), atCorriols(), "OFF_ROAD", moia(null, false));

        assertThat(result.timing().laps()).isEmpty();
        assertThat(result.processing().gateProposal()).isNotNull();
        assertThat(result.processing().gateProposal().crossingCount()).isGreaterThanOrEqualTo(2);
        assertThat(result.processing().trackContext().hasGate()).isFalse();
        assertThat(result.gateCrossings()).isEmpty();

        SessionProcessor.Result disabled = process(MoiaFixture.session(), atCorriols(), "OFF_ROAD", moia(null, true));

        assertThat(disabled.processing().gateProposal()).isNull();
        assertThat(disabled.processing().trackContext().gateProposalsDisabled()).isTrue();
    }

    @Test
    @DisplayName("D15 — circuit tancat amb perfil circuit: les mateixes voltes que abans, sense camps de xarxa i inPaddock nul (END-90)")
    void closedCircuitUnchanged() {
        List<TelemetrySample> raw = CalafatFixture.ride(5, d -> 40, 10, 1.5, false, 7);
        SiteVenue calafat = new SiteVenue(CALAFAT, CalafatFixture.PATH.get(0), null, null, List.of(new SiteTrack(VELOCIDAD, null, null, false,
            List.of(new SiteLayout(CalafatFixture.LAYOUT.layoutId(), "Principal", true, CalafatFixture.GEOMETRY)))));
        SessionAssociation association = SessionAssociation.fixedLayout(CALAFAT, VELOCIDAD,
            new AssociatedLayout(CalafatFixture.LAYOUT.layoutId(), "Principal", true));

        SessionProcessor.Result result = process(raw, association, "ASPHALT", calafat);

        assertThat(result.processing().timingModel()).isEqualTo(TimingModel.LAYOUT);
        assertThat(result.processing().profile()).isEqualTo(ProcessingProfile.CIRCUIT);
        assertThat(result.timing()).isEqualTo(LapTimer.time(Telemetry.recorded(raw), CalafatFixture.GEOMETRY).timing());
        assertThat(result.layout().geometry()).isEqualTo(CalafatFixture.GEOMETRY);
        assertThat(result.layout().trackName()).isEqualTo("Velocidad");
        assertThat(result.timing().laps()).allSatisfy(lap -> {
            assertThat(lap.direction()).isNull();
            assertThat(lap.gateStatus()).isNull();
        });
        assertThat(result.processing().stops()).allSatisfy(stop -> assertThat(stop.inPaddock()).isNull());
        assertThat(result.processing().trackContext()).isNull();
        assertThat(result.processing().paddockTrips()).isEmpty();
    }

    @Test
    @DisplayName("R86 — traçat sense meta o dibuix: model LAYOUT sense voltes ni snapshot del traçat")
    void notTimeableLayout() {
        List<TelemetrySample> raw = CalafatFixture.ride(2, d -> 40, 10, 1.5, false, 7);
        SiteVenue calafat = new SiteVenue(CALAFAT, CalafatFixture.PATH.get(0), null, null, List.of(new SiteTrack(VELOCIDAD, null, null, false,
            List.of(new SiteLayout(CalafatFixture.LAYOUT.layoutId(), "Principal", true, null)))));
        SessionAssociation association = SessionAssociation.fixedLayout(CALAFAT, VELOCIDAD,
            new AssociatedLayout(CalafatFixture.LAYOUT.layoutId(), "Principal", false));

        SessionProcessor.Result result = process(raw, association, "ASPHALT", calafat);

        assertThat(result.processing().timingModel()).isEqualTo(TimingModel.LAYOUT);
        assertThat(result.timing().laps()).isEmpty();
        assertThat(result.layout()).isNull();
        assertThat(result.processing().metrics()).isNotNull();
    }

    @Test
    @DisplayName("R14 i END-90 — sense recinte: model NONE amb el perfil de la moto, sense voltes, inPaddock nul i no és fora del recinte")
    void noVenue() {
        SessionAssociation none = new SessionAssociation(AssociationStatus.NO_VENUE, FixedLevel.NONE, null, null, null, List.of(), null);

        SessionProcessor.Result result = process(MoiaFixture.session(Altitude.NONE), none, "OFF_ROAD", null);

        assertThat(result.processing().timingModel()).isEqualTo(TimingModel.NONE);
        assertThat(result.processing().profile()).isEqualTo(ProcessingProfile.OFF_ROAD);
        assertThat(result.timing().laps()).isEmpty();
        assertThat(result.processing().stops()).isNotEmpty().allSatisfy(stop -> assertThat(stop.inPaddock()).isNull());
        assertThat(result.processing().outsideVenue()).isFalse();
        assertThat(result.processing().metrics().elevationGainMeters()).isNull();
        assertThat(result.processing().trackContext()).isNull();
    }

    @Test
    @DisplayName("Pla §0.10 — cap telemetria acceptada fa petar el processament: amb totes les mostres a 25 m, el perfil off-road no en deixa cap i no hi ha moviment ni voltes")
    void neverThrowsOnData() {
        List<TelemetrySample> raw = MoiaFixture.session(Altitude.NONE).stream()
            .map(s -> new TelemetrySample(s.timeMillis(), s.position(), s.speedMps(), 25.0, null))
            .toList();

        SessionProcessor.Result result = process(raw, atCorriols(), "OFF_ROAD", moia(GATE, false));

        assertThat(result.timing().laps()).isEmpty();
        assertThat(result.processing().metrics().movingMillis()).isZero();
        assertThat(result.processing().metrics().distanceMeters()).isZero();
        assertThat(result.processing().metrics().durationMillis()).isPositive();
        assertThat(result.processing().gateProposal()).isNull();
    }
}
