package com.ridei.identity.domain.port.out;

import java.security.PublicKey;
import java.time.Duration;
import java.util.Optional;

import com.ridei.identity.domain.model.UserId;
import com.ridei.identity.domain.model.UserRole;

public interface JwtPort {
    String generateAccessToken(UserId userId, UserRole role, int tokenVersion);
    String generateRefreshToken(UserId userId, int tokenVersion);
    boolean validateAccessToken(String token);
    boolean validateRefreshToken(String token);
    UserId extractUserId(String token);
    String extractRole(String token);
    int extractTokenVersion(String token);

    /** Token d'accés d'un servei (C§1.5): {@code sub} = nom del servei, rol {@code SERVICE}. */
    String generateServiceToken(String serviceName, Duration ttl);

    /** {@code iss} d'una asserció de client, sense verificar-ne la signatura (només per triar-ne la clau). */
    Optional<String> peekClientAssertionIssuer(String assertion);

    /**
     * Verifica una asserció de client (D1): signatura amb {@code key}, {@code iss = sub = clientId},
     * {@code aud} conté {@code audience}, no caducada, i {@code exp - iat <= maxLifetime}.
     */
    boolean verifyClientAssertion(String assertion, PublicKey key, String clientId, String audience, Duration maxLifetime);
}
