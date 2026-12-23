package com.ridei.sessions.infrastructure.adapter.out.circuits;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.domain.exception.NoGateProposalException;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.infrastructure.adapter.out.http.AuthorizationSupplier;
import com.ridei.sessions.infrastructure.adapter.out.http.UpstreamUnauthorizedException;

/**
 * C§3: el 401 amb cos és per al token del pilot reenviat. Si circuits rebutja el token de servei
 * (401 o 403), és una avaria nostra, no del pilot: 503, com fa el worker.
 */
class ServiceTokenRejectedTest {

    private static final VenueId VENUE = VenueId.of(UUID.fromString("10000000-0000-4000-8000-000000000001"));
    private static final TrackId TRACK = TrackId.of(UUID.fromString("20000000-0000-4000-8000-000000000001"));
    private static final Gate LINE = Gate.of(new GeoPoint(41.81, 2.10), new GeoPoint(41.8101, 2.10));
    private static final AuthorizationSupplier SERVICE = () -> "Bearer service";

    private static RestClient.Builder builder() {
        return RestClient.builder().baseUrl("http://circuits");
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"UNAUTHORIZED", "FORBIDDEN"})
    @DisplayName("END-11 i C§3 — confirmar la porta: si circuits rebutja el token de servei, el pilot rep 503, no 401")
    void gateWriterServiceTokenRejected(HttpStatus status) {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(ExpectedCount.once(), r -> {}).andRespond(withStatus(status));
        CircuitsGateWriterAdapter adapter = new CircuitsGateWriterAdapter(builder.build(), SERVICE);

        assertThatThrownBy(() -> adapter.createRiderGate(VENUE, TRACK, LINE)).isInstanceOf(ExternalServiceUnavailableException.class);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"UNAUTHORIZED", "FORBIDDEN"})
    @DisplayName("C§3 — catàleg amb el token de servei (cua de revisió, worker): un token rebutjat és 503")
    void serviceCatalogTokenRejected(HttpStatus status) {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(ExpectedCount.once(), r -> {}).andRespond(withStatus(status));
        CircuitsCatalogAdapter adapter = new CircuitsCatalogAdapter(builder.build(), SERVICE);

        assertThatThrownBy(() -> adapter.findSite(VENUE)).isInstanceOf(ExternalServiceUnavailableException.class);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("C§3 — catàleg amb el token del pilot: un 401 de circuits continua sent el 401 del pilot")
    void riderCatalogTokenRejected() {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(ExpectedCount.once(), r -> {}).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        CircuitsCatalogAdapter adapter = new CircuitsCatalogAdapter(builder.build(), AuthorizationSupplier.rider(() -> "Bearer rider"));

        assertThatThrownBy(() -> adapter.findSite(VENUE)).isInstanceOf(UpstreamUnauthorizedException.class);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("Pla §4.1 (decisió 2026-12-22) — la pista o el recinte ja no hi són: 409 NO_GATE_PROPOSAL")
    void gateWriterNotFound() {
        RestClient.Builder builder = builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(ExpectedCount.once(), r -> {}).andRespond(withStatus(HttpStatus.NOT_FOUND));
        CircuitsGateWriterAdapter adapter = new CircuitsGateWriterAdapter(builder.build(), SERVICE);

        assertThatThrownBy(() -> adapter.createRiderGate(VENUE, TRACK, LINE)).isInstanceOf(NoGateProposalException.class);
    }
}
