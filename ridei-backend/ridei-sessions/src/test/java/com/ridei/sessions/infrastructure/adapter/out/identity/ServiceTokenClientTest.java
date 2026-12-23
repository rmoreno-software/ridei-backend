package com.ridei.sessions.infrastructure.adapter.out.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

/** Token de servei de sessions (C§1.5, pla D1): asserció {@code private_key_jwt}, memòria cau i renovació. */
class ServiceTokenClientTest {

    private static final String URL = "http://identity/api/v1/auth/service-token";
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

    private final KeyPair keys = generate();
    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);
    private final Clock clock = new Clock() {
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private MockRestServiceServer server;
    private ServiceTokenClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://identity");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new ServiceTokenClient(builder.build(), "ridei-sessions",
            Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded()), clock);
    }

    @Test
    @DisplayName("D1 — l'asserció porta iss=sub=ridei-sessions, aud=ridei-identity i dura 60 s, signada amb la clau de sessions")
    void signsTheAssertion() {
        AtomicReference<String> body = new AtomicReference<>();
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.POST))
            .andExpect(request -> body.set(((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString()))
            .andRespond(withSuccess("{\"accessToken\":\"token-1\",\"expiresIn\":900}", MediaType.APPLICATION_JSON));

        assertThat(client.authorizationHeader()).isEqualTo("Bearer token-1");

        Claims claims = Jwts.parser().verifyWith(keys.getPublic()).clock(() -> java.util.Date.from(NOW)).build()
            .parseSignedClaims(read(body.get()).get("clientAssertion").asText()).getPayload();
        assertThat(claims.getIssuer()).isEqualTo("ridei-sessions");
        assertThat(claims.getSubject()).isEqualTo("ridei-sessions");
        assertThat(claims.getAudience()).containsExactly("ridei-identity");
        assertThat(Duration.between(claims.getIssuedAt().toInstant(), claims.getExpiration().toInstant())).isEqualTo(Duration.ofSeconds(60));
        server.verify();
    }

    @Test
    @DisplayName("D1 — el token es reutilitza i es renova quan li queda menys d'un minut")
    void cachesAndRenews() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"accessToken\":\"token-1\",\"expiresIn\":900}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"accessToken\":\"token-2\",\"expiresIn\":900}", MediaType.APPLICATION_JSON));

        assertThat(client.authorizationHeader()).isEqualTo("Bearer token-1");
        now.set(NOW.plusSeconds(800));
        assertThat(client.authorizationHeader()).isEqualTo("Bearer token-1");
        now.set(NOW.plusSeconds(841));
        assertThat(client.authorizationHeader()).isEqualTo("Bearer token-2");
        server.verify();
    }

    @Test
    @DisplayName("D1 — si identity no respon o rebutja l'asserció: ExternalServiceUnavailableException")
    void identityDown() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(client::authorizationHeader).isInstanceOf(ExternalServiceUnavailableException.class);
    }

    private static JsonNode read(String json) {
        try {
            return new ObjectMapper().readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
