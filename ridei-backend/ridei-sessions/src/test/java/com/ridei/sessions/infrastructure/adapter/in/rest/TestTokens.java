package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import io.jsonwebtoken.Jwts;

/** Par de claves ES256 de prueba y tokens con la misma forma que los de ridei-identity. */
final class TestTokens {

    static final UUID RIDER_ID = UUID.fromString("00000000-0000-4000-8000-0000000000aa");

    private static final KeyPair KEYS = generate();

    private TestTokens() {
    }

    static String publicKeyBase64() {
        return Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded());
    }

    static String rider() {
        return bearer(RIDER_ID.toString(), "RIDER");
    }

    static String admin() {
        return bearer(UUID.fromString("00000000-0000-4000-8000-0000000000bb").toString(), "ADMIN");
    }

    /** Token de servei d'identity (C§1.5): {@code sub} = nom del servei, sense {@code tv}. */
    static String service() {
        return bearer("ridei-sessions", "SERVICE");
    }

    private static String bearer(String subject, String role) {
        String token = Jwts.builder()
            .subject(subject)
            .claim("type", "access")
            .claim("role", role)
            .claim("tv", 0)
            .issuedAt(new Date())
            .expiration(Date.from(Instant.now().plusSeconds(600)))
            .signWith(KEYS.getPrivate())
            .compact();
        return "Bearer " + token;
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
