package com.ridei.sessions.infrastructure.adapter.in.rest;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.ridei.sessions.application.SessionDetail;
import com.ridei.sessions.application.SessionSummary;
import com.ridei.sessions.application.port.in.DeleteSessionUseCase;
import com.ridei.sessions.application.port.in.EditSessionUseCase;
import com.ridei.sessions.application.port.in.GetCornerAnalysisUseCase;
import com.ridei.sessions.application.port.in.GetLapTraceUseCase;
import com.ridei.sessions.application.port.in.GetPersonalRecordsUseCase;
import com.ridei.sessions.application.port.in.GetReferenceLapUseCase;
import com.ridei.sessions.application.port.in.GetSessionUseCase;
import com.ridei.sessions.application.port.in.ListSessionsUseCase;
import com.ridei.sessions.application.port.in.RecalculateSessionUseCase;
import com.ridei.sessions.application.port.in.RecordSessionUseCase;
import com.ridei.sessions.domain.SpeedFixture;
import com.ridei.sessions.domain.exception.SessionHasNoSamplesException;
import com.ridei.sessions.domain.exception.SessionNotFoundException;
import com.ridei.sessions.domain.model.Conditions;
import com.ridei.sessions.domain.model.Lap;
import com.ridei.sessions.domain.model.LapTiming;
import com.ridei.sessions.domain.model.LapTimePrecision;
import com.ridei.sessions.domain.model.LapTrace;
import com.ridei.sessions.domain.model.ManualLapTimeId;
import com.ridei.sessions.domain.model.PersonalRecord;
import com.ridei.sessions.domain.model.PersonalRecord.ManualBest;
import com.ridei.sessions.domain.model.PersonalRecord.RecordLap;
import com.ridei.sessions.domain.model.TimeSource;
import com.ridei.sessions.domain.model.LapTrace.TracePoint;
import com.ridei.sessions.domain.model.LapValidity;
import com.ridei.sessions.domain.model.MotorbikeId;
import com.ridei.sessions.domain.model.MotorbikeSnapshot;
import com.ridei.sessions.domain.model.RecordingTimeZone;
import com.ridei.sessions.domain.model.RiderId;
import com.ridei.sessions.domain.model.Session;
import com.ridei.sessions.domain.model.SessionId;
import com.ridei.sessions.domain.model.SpeedRange;
import com.ridei.sessions.infrastructure.config.SecurityConfig;

/** La API de sesiones con los casos de uso simulados: lo que los tests unitarios no ven (JSON, 404, 422). */
@WebMvcTest(controllers = SessionController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class SessionApiTest {

    private static final String SESSIONS = "/api/v1/sessions";
    private static final SessionId SESSION_ID = SessionId.of("50000000-0000-4000-8000-000000000001");
    private static final MotorbikeSnapshot BIKE = new MotorbikeSnapshot(
        MotorbikeId.of("40000000-0000-4000-8000-000000000001"), "Yamaha R6", "SPORT", "ASPHALT");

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

    @DynamicPropertySource
    static void jwt(DynamicPropertyRegistry registry) {
        registry.add("jwt.public-key", TestTokens::publicKeyBase64);
    }

    @Test
    @DisplayName("VEL-09 — sin vueltas válidas, \"speed\": null aparece en el detalle y en la lista")
    void speedIsAnExplicitNull() throws Exception {
        Session session = session(null, new Lap(1, Instant.parse("2026-06-14T16:01:00Z"), 112_000, List.of(28_000L, 28_000L, 28_000L, 28_000L),
            2_300, LapValidity.TOO_SHORT, new SpeedRange(70, 240), false));
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(session, false, true));
        when(listSessions.list(any())).thenReturn(List.of(new SessionSummary(session, false)));

        mvc.perform(get(SESSIONS + "/" + SESSION_ID.value()).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasKey("speed")))
            .andExpect(jsonPath("$.speed").value(nullValue()))
            .andExpect(jsonPath("$.laps[0].speed.minKmh").value(70.0));
        mvc.perform(get(SESSIONS).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0]", hasKey("speed")))
            .andExpect(jsonPath("$[0].speed").value(nullValue()));
    }

    @Test
    @DisplayName("VEL-22 — la sesión de otro piloto: detalle, traza y recálculo dan 404")
    void anotherRidersSessionIsNotFound() throws Exception {
        when(getSession.get(any(), any())).thenThrow(new SessionNotFoundException());
        when(lapTraces.trace(any(), any(), anyInt())).thenThrow(new SessionNotFoundException());
        when(recalculateSession.recalculate(any(), any())).thenThrow(new SessionNotFoundException());

        mvc.perform(get(SESSIONS + "/" + SESSION_ID.value()).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isNotFound());
        mvc.perform(get(SESSIONS + "/" + SESSION_ID.value() + "/laps/1/trace").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isNotFound());
        mvc.perform(post(SESSIONS + "/" + SESSION_ID.value() + "/recalculate").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("VEL-47 / VEL-49 / VEL-36 — timeZone en la lista y el detalle, hasStoredSamples y laps[].hasStop")
    void newFields() throws Exception {
        Session session = session(new RecordingTimeZone("Europe/Madrid"),
            valid(1, 80, 250, false), valid(2, 2, 252, true), valid(3, 78, 248, null));
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(session, true, false));
        when(listSessions.list(any())).thenReturn(List.of(new SessionSummary(session, true)));

        mvc.perform(get(SESSIONS + "/" + SESSION_ID.value()).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.timeZone").value("Europe/Madrid"))
            .andExpect(jsonPath("$.hasStoredSamples").value(false))
            .andExpect(jsonPath("$.laps[0].hasStop").value(false))
            .andExpect(jsonPath("$.laps[1].hasStop").value(true))
            .andExpect(jsonPath("$.laps[2]", hasKey("hasStop")))
            .andExpect(jsonPath("$.laps[2].hasStop").value(nullValue()))
            .andExpect(jsonPath("$.speed.minKmh").value(78.0))
            .andExpect(jsonPath("$.speed.maxKmh").value(250.0));
        mvc.perform(get(SESSIONS).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].timeZone").value("Europe/Madrid"));
    }

    @Test
    @DisplayName("VEL-55 — una sesión sin zona da \"timeZone\": null")
    void noTimeZone() throws Exception {
        when(getSession.get(any(), any())).thenReturn(new SessionDetail(session(null, valid(1, 80, 250, false)), false, true));

        mvc.perform(get(SESSIONS + "/" + SESSION_ID.value()).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasKey("timeZone")))
            .andExpect(jsonPath("$.timeZone").value(nullValue()))
            .andExpect(jsonPath("$.hasStoredSamples").value(true));
    }

    @Test
    @DisplayName("VEL-63 — el punto del pico sale con \"v\": null y la traza tiene máxima 248,0")
    void spikeInTheTrace() throws Exception {
        LapTrace trace = new LapTrace(1, 112_000, 2_341, List.of(
            point(0, 0, 180.0, 180.0),
            point(500, 10_000, 360.0, null),
            point(1_000, 20_000, 248.0, 248.0),
            point(1_500, 30_000, 150.0, 150.0)));
        when(lapTraces.trace(any(), any(), anyInt())).thenReturn(trace);

        mvc.perform(get(SESSIONS + "/" + SESSION_ID.value() + "/laps/1/trace").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.points[1]", hasKey("v")))
            .andExpect(jsonPath("$.points[1].v").value(nullValue()))
            .andExpect(jsonPath("$.points[2].v").value(248.0))
            .andExpect(jsonPath("$.minSpeedKmh").value(150.0))
            .andExpect(jsonPath("$.maxSpeedKmh").value(248.0));
    }

    @Test
    @DisplayName("VEL-64 — sin muestras: recálculo y trazas dan 422 \"Session has no stored samples\"")
    void sessionWithoutSamples() throws Exception {
        when(recalculateSession.recalculate(any(), any())).thenThrow(new SessionHasNoSamplesException());
        when(lapTraces.trace(any(), any(), anyInt())).thenThrow(new SessionHasNoSamplesException());
        when(lapTraces.idealTrace(any(), any())).thenThrow(new SessionHasNoSamplesException());

        for (var request : List.of(
            post(SESSIONS + "/" + SESSION_ID.value() + "/recalculate"),
            get(SESSIONS + "/" + SESSION_ID.value() + "/laps/1/trace"),
            get(SESSIONS + "/" + SESSION_ID.value() + "/ideal-lap/trace"))) {
            mvc.perform(request.header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message").value("Session has no stored samples"))
                .andExpect(jsonPath("$.code").value("SESSION_HAS_NO_SAMPLES"))
                .andExpect(jsonPath("$.timestamp").doesNotExist());
        }
    }

    @Test
    @DisplayName("D1 — el token de servei rep 403 sense cos fora dels endpoints que el fan servir")
    void serviceTokenIsRejected() throws Exception {
        mvc.perform(get(SESSIONS).header(HttpHeaders.AUTHORIZATION, TestTokens.service()))
            .andExpect(status().isForbidden())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(""));
        org.mockito.Mockito.verifyNoInteractions(listSessions);
    }

    @Test
    @DisplayName("END-13 — un pilot rep 403 a /api/v1/sessions/admin/**")
    void ridersCannotUseAdmin() throws Exception {
        mvc.perform(get(SESSIONS + "/admin/review-queue").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("VEL-11 / VEL-29 — /records: maxSpeedReachedAt y firstSessionStartedAt en ISO-8601 UTC, y null explícito con solo tiempos manuales")
    void recordsTieBreakFields() throws Exception {
        PersonalRecord gps = new PersonalRecord(SpeedFixture.LAYOUT.ref(), BIKE,
            Optional.of(new RecordLap(SESSION_ID, 1, 112_000, Instant.parse("2026-05-10T10:16:00Z"))),
            Optional.empty(), Optional.empty(), 2, 5, 0, List.of(),
            Optional.of(new SpeedRange(80, 240)),
            Optional.of(Instant.parse("2026-05-10T10:15:00Z")),
            Optional.of(Instant.parse("2026-03-01T09:00:00Z")));
        PersonalRecord manualOnly = new PersonalRecord(SpeedFixture.LAYOUT.ref(), BIKE,
            Optional.empty(), Optional.empty(),
            Optional.of(new ManualBest(ManualLapTimeId.newId(), 105_300, LapTimePrecision.TENTHS, LocalDate.of(2024, 5, 12), TimeSource.LAPTIMER)),
            0, 0, 1, List.of(), Optional.empty(), Optional.empty(), Optional.empty());
        when(personalRecords.records(any(), any(), any())).thenReturn(List.of(gps, manualOnly));

        mvc.perform(get(SESSIONS + "/records").header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].speed.maxKmh").value(240.0))
            .andExpect(jsonPath("$[0].maxSpeedReachedAt").value("2026-05-10T10:15:00Z"))
            .andExpect(jsonPath("$[0].firstSessionStartedAt").value("2026-03-01T09:00:00Z"))
            .andExpect(jsonPath("$[1]", hasKey("speed")))
            .andExpect(jsonPath("$[1].speed").value(nullValue()))
            .andExpect(jsonPath("$[1]", hasKey("maxSpeedReachedAt")))
            .andExpect(jsonPath("$[1].maxSpeedReachedAt").value(nullValue()))
            .andExpect(jsonPath("$[1]", hasKey("firstSessionStartedAt")))
            .andExpect(jsonPath("$[1].firstSessionStartedAt").value(nullValue()));
    }

    private static Session session(RecordingTimeZone timeZone, Lap... laps) {
        Instant start = Instant.parse("2026-06-14T16:00:00Z");
        return Session.reconstitute(SESSION_ID, RiderId.of(TestTokens.RIDER_ID), SpeedFixture.LAYOUT, BIKE, "Tanda",
            Conditions.UNKNOWN, null, timeZone, start, start.plusSeconds(1_800),
            new LapTiming(List.of(laps), 4, false), start, start);
    }

    private static Lap valid(int number, double min, double max, Boolean hasStop) {
        return new Lap(number, Instant.parse("2026-06-14T16:00:00Z").plusSeconds(120L * number), 112_000,
            List.of(28_000L, 28_000L, 28_000L, 28_000L), 2_340, LapValidity.VALID, new SpeedRange(min, max), hasStop);
    }

    private static TracePoint point(double distance, long elapsed, double raw, Double plausible) {
        return new TracePoint(distance, elapsed, raw, plausible, SpeedFixture.PLANE.toGeo(SpeedFixture.pointAt(distance)), null);
    }
}
