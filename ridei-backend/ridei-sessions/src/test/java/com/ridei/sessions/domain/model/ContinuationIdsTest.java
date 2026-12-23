package com.ridei.sessions.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ContinuationIdsTest {

    @Test
    @DisplayName("END-59 — UUID v5 (SHA-1): vector conegut de l'RFC 4122 (espai DNS, www.example.com)")
    void knownVector() {
        UUID dns = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");

        assertThat(ContinuationIds.v5(dns, "www.example.com")).isEqualTo(UUID.fromString("2ed6657d-e927-568b-95e1-2665a8aea6a2"));
    }

    @Test
    @DisplayName("END-59 — l'id de cada continuació és determinista, de versió 5, i diferent per a cada tros")
    void continuationIdsAreStable() {
        SessionId session = SessionId.of("7b0d3c1e-2f4a-4b5c-8d6e-9f0a1b2c3d4e");

        SessionId first = ContinuationIds.of(session, 1);

        assertThat(first).isEqualTo(ContinuationIds.of(session, 1));
        assertThat(first.value().version()).isEqualTo(5);
        assertThat(first.value().variant()).isEqualTo(2);
        assertThat(ContinuationIds.of(session, 2)).isNotEqualTo(first);
        assertThat(first.value()).isEqualTo(ContinuationIds.v5(ContinuationIds.NAMESPACE, session.value() + "/continuation/1"));
    }
}
