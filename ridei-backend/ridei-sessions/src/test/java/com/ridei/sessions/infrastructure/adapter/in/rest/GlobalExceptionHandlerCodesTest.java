package com.ridei.sessions.infrastructure.adapter.in.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.ResponseEntity;

import com.ridei.sessions.domain.exception.CatalogMismatchException;
import com.ridei.sessions.domain.exception.GateAlreadyExistsException;
import com.ridei.sessions.domain.exception.GateDirectionDecidedException;
import com.ridei.sessions.domain.exception.GateDirectionRequiredException;
import com.ridei.sessions.domain.exception.GateProposalsDisabledException;
import com.ridei.sessions.domain.exception.LayoutRequiredException;
import com.ridei.sessions.domain.exception.NoGateProposalException;
import com.ridei.sessions.domain.exception.NotATrailNetworkException;
import com.ridei.sessions.domain.exception.NotAvailableForTimingModelException;
import com.ridei.sessions.domain.exception.NoticeNotFoundException;
import com.ridei.sessions.domain.exception.SessionHasNoSamplesException;
import com.ridei.sessions.infrastructure.adapter.in.rest.exception.ApiError;

/** Contracte §3: estat i {@code code} de cada error nou de sessions. */
class GlobalExceptionHandlerCodesTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    static Stream<Arguments> codes() {
        return Stream.of(
            Arguments.of(new GateAlreadyExistsException(), 409, "GATE_ALREADY_EXISTS"),
            Arguments.of(new NoGateProposalException(), 409, "NO_GATE_PROPOSAL"),
            Arguments.of(new NotATrailNetworkException(), 422, "NOT_A_TRAIL_NETWORK"),
            Arguments.of(new GateProposalsDisabledException(), 422, "GATE_PROPOSALS_DISABLED"),
            Arguments.of(new GateDirectionRequiredException(), 422, "GATE_DIRECTION_REQUIRED"),
            Arguments.of(new GateDirectionDecidedException(), 422, "GATE_DIRECTION_DECIDED"),
            Arguments.of(new CatalogMismatchException("The track is not in the venue"), 422, "CATALOG_MISMATCH"),
            Arguments.of(new LayoutRequiredException(), 422, "LAYOUT_REQUIRED"),
            Arguments.of(new NotAvailableForTimingModelException(), 422, "NOT_AVAILABLE_FOR_TIMING_MODEL"),
            Arguments.of(new SessionHasNoSamplesException(), 422, "SESSION_HAS_NO_SAMPLES"),
            Arguments.of(new NoticeNotFoundException(), 404, null));
    }

    @DisplayName("END-45, END-87, END-89 — cada error nou respon amb l'estat i el code del contracte (§3)")
    @ParameterizedTest(name = "{2}")
    @MethodSource("codes")
    void mapsEveryNewError(RuntimeException ex, int status, String code) {
        ResponseEntity<ApiError> response = handler.handleDomain(ex);

        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody().code()).isEqualTo(code);
        assertThat(response.getBody().message()).isEqualTo(ex.getMessage());
    }
}
