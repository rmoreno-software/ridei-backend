package com.ridei.identity.infrastructure.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

/** Claims del token de servei (C§1.5). */
class JwtAdapterServiceTokenTest {

    private final KeyPair keys = newKeyPair();
    private final JwtAdapter jwt = new JwtAdapter(
        Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded()),
        Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()),
        60_000, 120_000);

    @Test
    @DisplayName("D1 — el token de servei és d'accés, amb rol SERVICE i el nom del servei com a sub")
    void serviceTokenClaims() {
        String token = jwt.generateServiceToken("ridei-sessions", Duration.ofMinutes(15));

        Claims claims = Jwts.parser().verifyWith(keys.getPublic()).build().parseSignedClaims(token).getPayload();
        assertThat(claims.getSubject()).isEqualTo("ridei-sessions");
        assertThat(claims.get("type", String.class)).isEqualTo("access");
        assertThat(claims.get("role", String.class)).isEqualTo("SERVICE");
        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime()).isEqualTo(900_000);
        assertThat(jwt.validateAccessToken(token)).isTrue();
    }

    @Test
    @DisplayName("D1 — un token de servei no té un UserId: extreure'l falla amb IllegalArgumentException")
    void serviceTokenHasNoUserId() {
        String token = jwt.generateServiceToken("ridei-sessions", Duration.ofMinutes(15));

        assertThatThrownBy(() -> jwt.extractUserId(token)).isInstanceOf(IllegalArgumentException.class);
    }

    private static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
