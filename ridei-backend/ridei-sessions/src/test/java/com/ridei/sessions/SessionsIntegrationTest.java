package com.ridei.sessions;

import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base dels tests d'integració (*IT, failsafe a {@code mvn verify}, cal Docker): context Spring
 * complet contra un Postgres 16 real, migrat per Flyway i validat per Hibernate
 * ({@code ddl-auto: validate}). Un sol contenidor per a totes les classes (pla D9).
 *
 * <p>El worker de la cua i el lector del registre de canvis passen un cop en arrencar i després
 * cada hora, perquè no agafin les feines dels tests. Circuits, garage i identity no hi són: les
 * crides fallen i només es registren.
 */
@SpringBootTest(properties = {
    "sessions.processing.worker-delay=PT1H",
    "sessions.catalog-changes.poll-delay=PT1H"
})
public abstract class SessionsIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void jwtPublicKey(DynamicPropertyRegistry registry) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        String publicKey = Base64.getEncoder().encodeToString(generator.generateKeyPair().getPublic().getEncoded());
        registry.add("jwt.public-key", () -> publicKey);
    }
}
