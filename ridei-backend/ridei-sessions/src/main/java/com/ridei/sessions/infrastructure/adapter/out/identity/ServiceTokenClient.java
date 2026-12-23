package com.ridei.sessions.infrastructure.adapter.out.identity;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;

import io.jsonwebtoken.Jwts;

/**
 * Token de servei de {@code ridei-sessions} (C§1.5, pla D1). S'autentica davant d'identity amb una
 * asserció {@code private_key_jwt} signada amb la clau ES256 pròpia de sessions
 * ({@code sessions.service-auth.private-key}): {@code iss=sub=ridei-sessions},
 * {@code aud=ridei-identity} i 60 s de vida. Cap secret compartit.
 *
 * <p>Guarda el token en memòria i el renova quan li queda menys d'un minut. Si identity no respon
 * o el rebutja: {@link ExternalServiceUnavailableException} (el procés en segon pla ho torna a
 * provar a la volta següent).
 */
public class ServiceTokenClient {

    static final String AUDIENCE = "ridei-identity";
    static final Duration ASSERTION_LIFETIME = Duration.ofSeconds(60);
    static final Duration RENEW_BEFORE = Duration.ofMinutes(1);

    private final RestClient identity;
    private final String clientId;
    private final String privateKeyBase64;
    private final Clock clock;

    private PrivateKey privateKey;

    private String token;
    private Instant expiresAt = Instant.MIN;

    public ServiceTokenClient(RestClient identity, String clientId, String privateKeyBase64, Clock clock) {
        this.identity = identity;
        this.clientId = clientId;
        this.privateKeyBase64 = privateKeyBase64;
        this.clock = clock;
    }

    /** {@code Bearer …} vigent, demanat a identity si cal. */
    public synchronized String authorizationHeader() {
        Instant now = clock.instant();
        if (token == null || !now.isBefore(expiresAt.minus(RENEW_BEFORE))) {
            TokenResponse response = request(assertion(now));
            token = response.accessToken();
            expiresAt = now.plusSeconds(response.expiresIn());
        }
        return "Bearer " + token;
    }

    private String assertion(Instant now) {
        // La clau es llegeix en el primer ús: sense configurar, l'API del pilot continua funcionant
        // i només falla el treball en segon pla.
        if (privateKey == null) privateKey = parse(privateKeyBase64);
        return Jwts.builder()
            .issuer(clientId)
            .subject(clientId)
            .audience().add(AUDIENCE).and()
            .id(UUID.randomUUID().toString())
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plus(ASSERTION_LIFETIME)))
            .signWith(privateKey, Jwts.SIG.ES256)
            .compact();
    }

    private TokenResponse request(String assertion) {
        TokenResponse response;
        try {
            response = identity.post()
                .uri("/api/v1/auth/service-token")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new TokenRequest(assertion))
                .retrieve()
                .body(TokenResponse.class);
        } catch (RestClientException e) {
            throw new ExternalServiceUnavailableException("The identity service", e);
        }
        if (response == null || response.accessToken() == null || response.expiresIn() <= 0) {
            throw new ExternalServiceUnavailableException("The identity service", null);
        }
        return response;
    }

    private static PrivateKey parse(String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("sessions.service-auth.private-key is not configured");
        }
        try {
            return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64.trim())));
        } catch (Exception e) {
            throw new IllegalStateException("Invalid sessions.service-auth.private-key", e);
        }
    }

    record TokenRequest(String clientAssertion) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokenResponse(String accessToken, long expiresIn) {}
}
