package com.ridei.garage.infrastructure.config;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;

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

import com.ridei.garage.application.port.in.ListBrandsUseCase;
import com.ridei.garage.infrastructure.adapter.in.rest.BrandController;

import io.jsonwebtoken.Jwts;

/** Convencions d'auth del contracte de sesiones-enduro: el token de servei (rol SERVICE) rep 403 a garage. */
@WebMvcTest(controllers = BrandController.class)
@Import(SecurityConfig.class)
class ServiceTokenRejectedTest {

    private static final KeyPair KEYS = generate();

    @Autowired MockMvc mvc;
    @MockBean ListBrandsUseCase listBrands;

    @DynamicPropertySource
    static void jwt(DynamicPropertyRegistry registry) {
        registry.add("jwt.public-key", () -> Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded()));
    }

    @Test
    @DisplayName("D1 — un token SERVICE rep 403 sense cos; un pilot continua entrant")
    void serviceTokenIsForbidden() throws Exception {
        when(listBrands.listAll()).thenReturn(List.of());

        mvc.perform(get("/api/v1/garage/brands").header(HttpHeaders.AUTHORIZATION, token("ridei-sessions", "SERVICE")))
            .andExpect(status().isForbidden())
            .andExpect(content().string(""));
        mvc.perform(get("/api/v1/garage/brands").header(HttpHeaders.AUTHORIZATION, token(UUID.randomUUID().toString(), "RIDER")))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/garage/brands"))
            .andExpect(status().isUnauthorized());
    }

    private static String token(String subject, String role) {
        return "Bearer " + Jwts.builder()
            .subject(subject)
            .claim("type", "access")
            .claim("role", role)
            .issuedAt(new Date())
            .expiration(Date.from(Instant.now().plusSeconds(600)))
            .signWith(KEYS.getPrivate())
            .compact();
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
