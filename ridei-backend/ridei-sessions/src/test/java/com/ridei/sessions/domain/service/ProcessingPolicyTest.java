package com.ridei.sessions.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.service.ProcessingPolicy.Decision;

class ProcessingPolicyTest {

    private static TrackRef track(String discipline, TrackType type) {
        return new TrackRef(TrackId.of(UUID.randomUUID().toString()), "Pista", discipline, type);
    }

    @Test
    @DisplayName("END-49 a — enduro TRAIL_NETWORK: model de xarxa i perfil off-road")
    void enduroTrailNetwork() {
        assertThat(ProcessingPolicy.decide(track("ENDURO", TrackType.TRAIL_NETWORK), false, "OFF_ROAD"))
            .isEqualTo(new Decision(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD));
    }

    @Test
    @DisplayName("END-49 b — motocròs carregat com a TRAIL_NETWORK: model de xarxa i perfil off-road")
    void motocrossTrailNetwork() {
        assertThat(ProcessingPolicy.decide(track("MOTOCROSS", TrackType.TRAIL_NETWORK), false, "ASPHALT"))
            .isEqualTo(new Decision(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD));
    }

    @Test
    @DisplayName("END-49 c — enduro de circuit tancat amb traçat: model de traçat i perfil off-road")
    void enduroClosedCircuit() {
        assertThat(ProcessingPolicy.decide(track("ENDURO", TrackType.CLOSED_CIRCUIT), true, "OFF_ROAD"))
            .isEqualTo(new Decision(TimingModel.LAYOUT, ProcessingProfile.OFF_ROAD));
    }

    @Test
    @DisplayName("END-49 d — velocitat: model de traçat i perfil circuit")
    void roadRacing() {
        assertThat(ProcessingPolicy.decide(track("ROAD_RACING", TrackType.CLOSED_CIRCUIT), true, "OFF_ROAD"))
            .isEqualTo(new Decision(TimingModel.LAYOUT, ProcessingProfile.CIRCUIT));
    }

    @Test
    @DisplayName("END-49 e, END-51 — trial: sense model de cronometratge i perfil off-road, encara que tingui traçat")
    void trial() {
        assertThat(ProcessingPolicy.decide(track("TRIAL", TrackType.CLOSED_CIRCUIT), true, "ASPHALT"))
            .isEqualTo(new Decision(TimingModel.NONE, ProcessingProfile.OFF_ROAD));
    }

    @Test
    @DisplayName("END-50 — sense recinte, el perfil surt de la moto: asfalt → circuit; mixta, off-road o sense tipus → off-road")
    void noVenueUsesMotorbike() {
        assertThat(ProcessingPolicy.decide(null, false, "ASPHALT")).isEqualTo(new Decision(TimingModel.NONE, ProcessingProfile.CIRCUIT));
        assertThat(ProcessingPolicy.decide(null, false, "MIXED")).isEqualTo(new Decision(TimingModel.NONE, ProcessingProfile.OFF_ROAD));
        assertThat(ProcessingPolicy.decide(null, false, "OFF_ROAD")).isEqualTo(new Decision(TimingModel.NONE, ProcessingProfile.OFF_ROAD));
        assertThat(ProcessingPolicy.decide(null, false, null)).isEqualTo(new Decision(TimingModel.NONE, ProcessingProfile.OFF_ROAD));
    }

    @Test
    @DisplayName("END-50 — en associar-la a una pista d'enduro TRAIL_NETWORK, la pista preval sobre la moto d'asfalt")
    void trackWinsOverMotorbike() {
        assertThat(ProcessingPolicy.decide(track("ENDURO", TrackType.TRAIL_NETWORK), false, "ASPHALT").profile())
            .isEqualTo(ProcessingProfile.OFF_ROAD);
    }

    @Test
    @DisplayName("C§1.8 — pendent de triar traçat: sense model, amb el perfil de la pista")
    void closedCircuitWithoutLayout() {
        assertThat(ProcessingPolicy.decide(track("ROAD_RACING", TrackType.CLOSED_CIRCUIT), false, "OFF_ROAD"))
            .isEqualTo(new Decision(TimingModel.NONE, ProcessingProfile.CIRCUIT));
        assertThat(ProcessingPolicy.decide(track("ENDURO", TrackType.CLOSED_CIRCUIT), false, "ASPHALT"))
            .isEqualTo(new Decision(TimingModel.NONE, ProcessingProfile.OFF_ROAD));
    }
}
