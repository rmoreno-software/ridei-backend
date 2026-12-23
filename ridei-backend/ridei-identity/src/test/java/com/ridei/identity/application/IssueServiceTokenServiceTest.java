package com.ridei.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.identity.domain.exception.InvalidServiceCredentialsException;
import com.ridei.identity.domain.port.out.ServiceClientRegistryPort;
import com.ridei.identity.infrastructure.adapter.out.security.JwtAdapter;

import io.jsonwebtoken.Jwts;

/** Token de servei (C§1.5, decisió D1 del pla): asserció de client signada amb ES256. */
class IssueServiceTokenServiceTest {

    private static final String CLIENT = "ridei-sessions";

    private final KeyPair identityKeys = newKeyPair();
    private final KeyPair sessionsKeys = newKeyPair();
    private final JwtAdapter jwt = new JwtAdapter(
        encode(identityKeys.getPrivate().getEncoded()),
        encode(identityKeys.getPublic().getEncoded()),
        60_000, 120_000);
    private final ServiceClientRegistryPort registry =
        clientId -> Optional.ofNullable(Map.of(CLIENT, sessionsKeys.getPublic()).get(clientId));
    private final IssueServiceTokenService service =
        new IssueServiceTokenService(jwt, registry, Duration.ofMinutes(15));

    @Test
    @DisplayName("D1 — una asserció vàlida dona un token SERVICE de 15 min")
    void validAssertionIssuesServiceToken() {
        ServiceToken token = service.issue(new IssueServiceTokenCommand(
            assertion(sessionsKeys, CLIENT, "ridei-identity", 0, 60)));

        assertThat(token.expiresIn()).isEqualTo(900);
        assertThat(jwt.validateAccessToken(token.accessToken())).isTrue();
        assertThat(jwt.extractRole(token.accessToken())).isEqualTo("SERVICE");
    }

    @Test
    @DisplayName("D1 — una asserció signada amb una altra clau es rebutja")
    void assertionSignedWithAnotherKeyIsRejected() {
        String forged = assertion(newKeyPair(), CLIENT, "ridei-identity", 0, 60);

        assertThatThrownBy(() -> service.issue(new IssueServiceTokenCommand(forged)))
            .isInstanceOf(InvalidServiceCredentialsException.class);
    }

    @Test
    @DisplayName("D1 — una asserció amb una audiència incorrecta es rebutja")
    void wrongAudienceIsRejected() {
        String wrongAud = assertion(sessionsKeys, CLIENT, "ridei-circuits", 0, 60);

        assertThatThrownBy(() -> service.issue(new IssueServiceTokenCommand(wrongAud)))
            .isInstanceOf(InvalidServiceCredentialsException.class);
    }

    @Test
    @DisplayName("D1 — una asserció caducada es rebutja")
    void expiredAssertionIsRejected() {
        String expired = assertion(sessionsKeys, CLIENT, "ridei-identity", -120, -60);

        assertThatThrownBy(() -> service.issue(new IssueServiceTokenCommand(expired)))
            .isInstanceOf(InvalidServiceCredentialsException.class);
    }

    @Test
    @DisplayName("D1 — una asserció de més de 60 s de vida es rebutja")
    void tooLongLivedAssertionIsRejected() {
        String longLived = assertion(sessionsKeys, CLIENT, "ridei-identity", 0, 3600);

        assertThatThrownBy(() -> service.issue(new IssueServiceTokenCommand(longLived)))
            .isInstanceOf(InvalidServiceCredentialsException.class);
    }

    @Test
    @DisplayName("D1 — un client desconegut es rebutja")
    void unknownClientIsRejected() {
        String unknown = assertion(sessionsKeys, "ridei-garage", "ridei-identity", 0, 60);

        assertThatThrownBy(() -> service.issue(new IssueServiceTokenCommand(unknown)))
            .isInstanceOf(InvalidServiceCredentialsException.class);
    }

    @Test
    @DisplayName("D1 — un text que no és un JWT es rebutja")
    void garbageIsRejected() {
        assertThatThrownBy(() -> service.issue(new IssueServiceTokenCommand("not-a-jwt")))
            .isInstanceOf(InvalidServiceCredentialsException.class);
        assertThatThrownBy(() -> service.issue(new IssueServiceTokenCommand(null)))
            .isInstanceOf(InvalidServiceCredentialsException.class);
    }

    private static String assertion(KeyPair keys, String client, String audience, long iatOffsetSeconds, long expOffsetSeconds) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
            .issuer(client)
            .subject(client)
            .audience().add(audience).and()
            .issuedAt(new Date(now + iatOffsetSeconds * 1000))
            .expiration(new Date(now + expOffsetSeconds * 1000))
            .signWith(keys.getPrivate(), Jwts.SIG.ES256)
            .compact();
    }

    static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
