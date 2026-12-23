package com.ridei.sessions.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Credencials de sessions davant d'identity (pla D1): {@code client-id} i clau privada ES256 (PKCS#8, base64). */
@ConfigurationProperties(prefix = "sessions.service-auth")
public record ServiceAuthProperties(String clientId, String privateKey) {

    public ServiceAuthProperties {
        if (clientId == null || clientId.isBlank()) clientId = "ridei-sessions";
    }
}
