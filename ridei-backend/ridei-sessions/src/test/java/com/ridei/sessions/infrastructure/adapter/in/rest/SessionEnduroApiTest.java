package com.ridei.sessions.infrastructure.adapter.in.rest;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.ridei.sessions.application.ChangeAssociationCommand;
import com.ridei.sessions.application.RecordSessionResult;
import com.ridei.sessions.application.SessionDetail;
import com.ridei.sessions.application.port.in.ChangeSessionAssociationUseCase;
import com.ridei.sessions.application.port.in.DeleteSessionUseCase;
import com.ridei.sessions.application.port.in.EditSessionUseCase;
import com.ridei.sessions.application.port.in.GateMarkUseCase;
import com.ridei.sessions.application.port.in.GateProposalUseCase;
import com.ridei.sessions.application.port.in.GetCornerAnalysisUseCase;
import com.ridei.sessions.application.port.in.GetEngineHoursUseCase;
import com.ridei.sessions.application.port.in.GetLapTraceUseCase;
import com.ridei.sessions.application.port.in.GetPersonalRecordsUseCase;
import com.ridei.sessions.application.port.in.GetReferenceLapUseCase;
import com.ridei.sessions.application.port.in.GetSessionUseCase;
import com.ridei.sessions.application.port.in.ListSessionsUseCase;
import com.ridei.sessions.application.port.in.NoticesUseCase;
import com.ridei.sessions.application.port.in.RecalculateSessionUseCase;
import com.ridei.sessions.application.port.in.RecordSessionUseCase;
import com.ridei.sessions.application.port.in.SessionsAdminUseCase;
import com.ridei.sessions.domain.exception.GateAlreadyExistsException;
import com.ridei.sessions.domain.exception.NoticeNotFoundException;
import com.ridei.sessions.domain.model.AltitudeSource;
import com.ridei.sessions.domain.model.AssociationStatus;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.Continuation;
import com.ridei.sessions.domain.model.FixedLevel;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GateDiscardReason;
import com.ridei.sessions.domain.model.GateProposal;
import com.ridei.sessions.domain.model.GateStatus;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapDirection;
import com.ridei.sessions.domain.model.LapSource;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.Notice;
import com.ridei.sessions.domain.model.NoticeType;
import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.ProcessingState;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionAssociation;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SessionMetrics;
import com.ridei.sessions.domain.model.SessionProcessing;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackContext;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.model.VenueRef;
import com.ridei.sessions.infrastructure.config.SecurityConfig;

/** Els endpoints de sesiones-enduro (C§1.7–§1.13) amb els casos d'ús simulats: JSON, codis i permisos. */
@WebMvcTest(controllers = {SessionController.class, SessionActionsController.class, EngineHoursController.class,
    NoticeController.class, SessionsAdminController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class SessionEnduroApiTest {

    private static final String SESSIONS = "/api/v1/sessions";
    private static final SessionId SESSION_ID = SessionId.of("50000000-0000-4000-8000-000000000001");
    private static final MotorbikeSnapshot KTM = new MotorbikeSnapshot(
        MotorbikeId.of("40000000-0000-4000-8000-000000000002"), "KTM 300 EXC", "ENDURO", "OFF_ROAD");
    private static final VenueRef MOIA = new VenueRef(VenueId.of("10000000-0000-4000-8000-000000000001"), "Enduro Moià");
    private static final TrackRef CORRIOLS = new TrackRef(
        TrackId.of("20000000-0000-4000-8000-000000000001"), "Corriols", "ENDURO", TrackType.TRAIL_NETWORK);
    private static final Instant START = Instant.parse("2026-06-14T08:00:00Z");
    private static final String LINE = "[{\"latitude\":41.8101,\"longitude\":2.1001},{\"latitude\":41.8101,\"longitude\":2.1003}]";

    @Autowired MockMvc mvc;

    @MockBean RecordSessionUseCase recordSession;
    @MockBean ListSessionsUseCase listSessions;
    @MockBean GetSessionUseCase getSession;
    @MockBean EditSessionUseCase editSession;
    @MockBean RecalculateSessionUseCase recalculateSession;
    @MockBean DeleteSessionUseCase deleteSession;
    @MockBean GetLapTraceUseCase lapTraces;
    @MockBean GetCornerAnalysisUseCase cornerAnalysis;
    @MockBean GetPersonalRecordsUseCase personalRecords;
    @MockBean GetReferenceLapUseCase referenceLap;
    @MockBean GateProposalUseCase gateProposals;
    @MockBean GateMarkUseCase gateMarks;
    @MockBean ChangeSessionAssociationUseCase changeAssociation;
    @MockBean GetEngineHoursUseCase engineHours;
    @MockBean NoticesUseCase notices;
    @MockBean SessionsAdminUseCase admin;

    @DynamicPropertySource
    static void jwt(DynamicPropertyRegistry registry) {
        registry.add("jwt.public-key", TestTokens::publicKeyBase64);
    }

    @Test
    @DisplayName("END-100 i D2 — una pujada desada per processar en segon pla respon 202 PENDING, sense recinte, amb nuls explícits")
    void pendingUploadIsAccepted() throws Exception {
        Session pending = Session.reconstitute(SESSION_ID, RiderId.of(TestTokens.RIDER_ID),
            new SessionAssociation(AssociationStatus.NO_VENUE, FixedLevel.NONE, null, null, null, List.of(), GeoPoint.of(41.81, 2.10)),
            null, KTM, null, Conditions.UNKNOWN, null, null, START, START.plusSeconds(3_600), LapTiming.NONE,
            SessionProcessing.pending(TimingModel.NONE, ProcessingProfile.OFF_ROAD, null, AltitudeSource.GPS),
            Continuation.NONE, List.of(), START, START);
        when(recordSession.record(any())).thenReturn(new RecordSessionResult(pending, true, true));
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(pending, false, true));

        mvc.perform(put(SESSIONS + "/" + SESSION_ID.value()).header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"motorbikeId\":\"" + KTM.motorbikeId().value() + "\",\"fixedLevel\":\"NONE\",\"samples\":" + samples() + "}"))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.processingState").value("PENDING"))
            .andExpect(jsonPath("$", hasKey("venue")))
            .andExpect(jsonPath("$.venue").value(nullValue()))
            .andExpect(jsonPath("$.layout").value(nullValue()))
            .andExpect(jsonPath("$.metrics").value(nullValue()))
            .andExpect(jsonPath("$.association.status").value("NO_VENUE"))
            .andExpect(jsonPath("$.association.suggestedPin.latitude").value(41.81))
            .andExpect(jsonPath("$.gateMarking").value(nullValue()));
    }

    @Test
    @DisplayName("C§1.7 — fixedLevel desconegut respon 400")
    void unknownFixedLevel() throws Exception {
        mvc.perform(put(SESSIONS + "/" + SESSION_ID.value()).header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"motorbikeId\":\"" + KTM.motorbikeId().value() + "\",\"fixedLevel\":\"ALL\",\"samples\":" + samples() + "}"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(recordSession);
    }

    @Test
    @DisplayName("END-10, END-42 i END-57 — el detall d'una sessió de xarxa: pista, layout null, voltes de xarxa i proposta descartada")
    void networkDetail() throws Exception {
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(network(), false, true, true));

        mvc.perform(get(SESSIONS + "/" + SESSION_ID.value()).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.venue.name").value("Enduro Moià"))
            .andExpect(jsonPath("$.track.type").value("TRAIL_NETWORK"))
            .andExpect(jsonPath("$.trackName").value("Corriols"))
            .andExpect(jsonPath("$", hasKey("layout")))
            .andExpect(jsonPath("$.layout").value(nullValue()))
            .andExpect(jsonPath("$.timingModel").value("NETWORK"))
            .andExpect(jsonPath("$.metrics.movingMillis").value(5_520_000))
            .andExpect(jsonPath("$.bestLap").value(nullValue()))
            .andExpect(jsonPath("$.laps[0].timeMillis").value(nullValue()))
            .andExpect(jsonPath("$.laps[0].direction").value("GATE"))
            .andExpect(jsonPath("$.laps[0].gateStatus").value("PENDING_REVIEW"))
            .andExpect(jsonPath("$.laps[0].source").value("GPS"))
            .andExpect(jsonPath("$.laps[0].best").value(false))
            .andExpect(jsonPath("$.gateProposal.crossingCount").value(5))
            .andExpect(jsonPath("$.gateProposal.discardedByMe").value(true))
            .andExpect(jsonPath("$.gateProposal.line[0].latitude").value(41.8101))
            .andExpect(jsonPath("$.gateMarking.allowed").value(true))
            .andExpect(jsonPath("$.gateMarking.reason").value(nullValue()));
    }

    @Test
    @DisplayName("END-11 i END-45 — confirmar sense cos fa servir la proposta; amb porta, 409 GATE_ALREADY_EXISTS")
    void confirmProposal() throws Exception {
        when(gateProposals.confirm(any(), eq(SESSION_ID), isNull())).thenReturn(network());
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(network(), false, true));

        mvc.perform(post(SESSIONS + "/" + SESSION_ID.value() + "/gate-proposal/confirm").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.track.name").value("Corriols"));

        when(gateProposals.confirm(any(), eq(SESSION_ID), any())).thenThrow(new GateAlreadyExistsException());
        mvc.perform(post(SESSIONS + "/" + SESSION_ID.value() + "/gate-proposal/confirm").header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content("{\"line\":" + LINE + "}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("GATE_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("END-52 — descartar amb un motiu desconegut o sense motiu respon 400; amb NOT_THE_START, 200")
    void discardProposal() throws Exception {
        String url = SESSIONS + "/" + SESSION_ID.value() + "/gate-proposal/discard";
        mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"BORING\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());

        when(gateProposals.discard(any(), eq(SESSION_ID), eq(GateDiscardReason.NOT_THE_START))).thenReturn(network());
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(network(), false, true, true));
        mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"NOT_THE_START\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.gateProposal.discardedByMe").value(true));
    }

    @Test
    @DisplayName("END-87 — preview torna creuaments, si cal triar el sentit i la línia orientada; una orientació desconeguda és 400")
    void gateMarks() throws Exception {
        Gate oriented = Gate.of(GeoPoint.of(41.8101, 2.1003), GeoPoint.of(41.8101, 2.1001));
        when(gateMarks.preview(any(), eq(SESSION_ID), any())).thenReturn(new GateMarkUseCase.Preview(4, false, oriented));

        mvc.perform(post(SESSIONS + "/" + SESSION_ID.value() + "/gate-marks/preview").header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content("{\"line\":" + LINE + "}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.crossingCount").value(4))
            .andExpect(jsonPath("$.directionRequired").value(false))
            .andExpect(jsonPath("$.line[0].longitude").value(2.1003));

        mvc.perform(post(SESSIONS + "/" + SESSION_ID.value() + "/gate-marks").header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content("{\"line\":" + LINE + ",\"orientation\":\"SIDEWAYS\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post(SESSIONS + "/" + SESSION_ID.value() + "/gate-marks").header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content("{\"line\":[{\"latitude\":41.8101,\"longitude\":2.1001}],\"orientation\":\"MAJORITY\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("END-17 i END-19 — associar: noVenue amb un recinte és 400; un cos vàlid arriba al cas d'ús i torna el detall")
    void association() throws Exception {
        String url = SESSIONS + "/" + SESSION_ID.value() + "/association";
        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"noVenue\":true,\"venueId\":\"" + MOIA.id().value() + "\"}"))
            .andExpect(status().isBadRequest());

        when(changeAssociation.change(any())).thenReturn(network());
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(network(), false, true));
        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"venueId\":\"" + MOIA.id().value() + "\",\"trackId\":\"" + CORRIOLS.id().value() + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.association.status").value("ASSOCIATED"));
        verify(changeAssociation).change(new ChangeAssociationCommand(RiderId.of(TestTokens.RIDER_ID), SESSION_ID, MOIA.id(),
            CORRIOLS.id(), null, false));
    }

    @Test
    @DisplayName("END-24 i END-43 — hores de motor per moto, amb la part estimada")
    void engineHours() throws Exception {
        when(engineHours.engineHours(any(), isNull())).thenReturn(List.of(
            new GetEngineHoursUseCase.MotorbikeHours(KTM.motorbikeId(), "KTM 300 EXC", 446_400_000, 21_600_000, 64)));

        mvc.perform(get(SESSIONS + "/engine-hours").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].motorbikeId").value(KTM.motorbikeId().value().toString()))
            .andExpect(jsonPath("$[0].motorbikeName").value("KTM 300 EXC"))
            .andExpect(jsonPath("$[0].totalMillis").value(446_400_000))
            .andExpect(jsonPath("$[0].estimatedMillis").value(21_600_000))
            .andExpect(jsonPath("$[0].sessionCount").value(64));
        mvc.perform(get(SESSIONS + "/engine-hours?motorbikeId=nope").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("END-95 — avisos no llegits; ack respon 204, i 404 si l'avís no és del pilot")
    void notices() throws Exception {
        UUID noticeId = UUID.fromString("60000000-0000-4000-8000-000000000001");
        when(notices.unread(any())).thenReturn(List.of(new Notice(noticeId, RiderId.of(TestTokens.RIDER_ID), NoticeType.VENUE_CHOICE_NEEDED,
            List.of(SESSION_ID), null, Instant.parse("2026-12-21T10:00:00Z"), null)));

        mvc.perform(get(SESSIONS + "/notices").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(noticeId.toString()))
            .andExpect(jsonPath("$[0].type").value("VENUE_CHOICE_NEEDED"))
            .andExpect(jsonPath("$[0].sessionIds[0]").value(SESSION_ID.value().toString()))
            .andExpect(jsonPath("$[0].createdAt").value("2026-12-21T10:00:00Z"));

        mvc.perform(post(SESSIONS + "/notices/" + noticeId + "/ack").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isNoContent());
        doThrow(new NoticeNotFoundException()).when(notices).acknowledge(any(), eq(noticeId));
        mvc.perform(post(SESSIONS + "/notices/" + noticeId + "/ack").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("END-13 — la cua de revisió de sessions: un pilot rep 403; l'administrador, la pàgina amb el format de circuits")
    void reviewQueue() throws Exception {
        mvc.perform(get(SESSIONS + "/admin/review-queue").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isForbidden());

        Gate line = Gate.of(GeoPoint.of(41.8101, 2.1001), GeoPoint.of(41.8101, 2.1003));
        when(admin.reviewQueue(isNull(), isNull(), eq(0), eq(20))).thenReturn(new SessionsAdminUseCase.ReviewPage(List.of(
            new SessionsAdminUseCase.ReviewItem(SessionsAdminUseCase.ReviewKind.GATE_TO_FLIP, MOIA.id(), MOIA.name(), CORRIOLS.id(),
                CORRIOLS.name(), Instant.parse("2026-12-21T07:00:00Z"), line, 4, 3, 12)), 0, 20, 1, 1));

        mvc.perform(get(SESSIONS + "/admin/review-queue").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].kind").value("GATE_TO_FLIP"))
            .andExpect(jsonPath("$.content[0].trackName").value("Corriols"))
            .andExpect(jsonPath("$.content[0].line[1].longitude").value(2.1003))
            .andExpect(jsonPath("$.content[0].oppositeRiderCount").value(3))
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    @DisplayName("END-87 i END-53 — desestimar l'avís de girar respon 204; l'impacte de la porta porta variantCount 0")
    void adminTrackActions() throws Exception {
        String track = SESSIONS + "/admin/tracks/" + CORRIOLS.id().value();
        mvc.perform(post(track + "/gate-flip-warning/dismiss").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isNoContent());
        verify(admin).dismissGateFlipWarning(CORRIOLS.id());

        when(admin.gateImpact(CORRIOLS.id())).thenReturn(new SessionsAdminUseCase.GateImpact(37, 5, 0));
        mvc.perform(get(track + "/gate-impact").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.lapCount").value(37))
            .andExpect(jsonPath("$.riderCount").value(5))
            .andExpect(jsonPath("$.variantCount").value(0));
        mvc.perform(get(track + "/gate-impact").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isForbidden());
    }

    private static Session network() {
        Lap gap = new Lap(1, START.plusSeconds(120), null, List.of(), 10_000, LapValidity.GPS_GAP, null, false, null,
            LapDirection.GATE, false, GateStatus.PENDING_REVIEW, LapSource.GPS);
        SessionProcessing processing = new SessionProcessing(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD, ProcessingState.PROCESSED,
            new SessionMetrics(6_000_000, 5_520_000, 32_500, 540L, AltitudeSource.BAROMETER, 1), List.of(), List.of(), false,
            new GateProposal(GeoPoint.of(41.8101, 2.1001), GeoPoint.of(41.8101, 2.1003), 5, 3), null, AltitudeSource.BAROMETER,
            new TrackContext(false, false));
        return Session.reconstitute(SESSION_ID, RiderId.of(TestTokens.RIDER_ID),
            new SessionAssociation(AssociationStatus.ASSOCIATED, FixedLevel.NONE, MOIA, CORRIOLS, null, List.of(), null),
            null, KTM, null, Conditions.UNKNOWN, null, null, START, START.plusSeconds(6_000), new LapTiming(List.of(gap), 0, false),
            processing, Continuation.NONE, List.of(), START, START);
    }

    private static String samples() {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < 12; i++) {
            if (i > 0) json.append(',');
            json.append("{\"t\":").append(START.toEpochMilli() + i * 1000L)
                .append(",\"lat\":41.81").append(",\"lon\":").append(2.1 + i * 0.0001).append('}');
        }
        return json.append(']').toString();
    }
}
