package com.ridei.sessions.infrastructure.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Dónde están ridei-circuits, ridei-garage y ridei-identity, y cuánto esperarlos. */
@ConfigurationProperties(prefix = "sessions.clients")
public record ClientsProperties(
    String circuitsBaseUrl,
    String garageBaseUrl,
    String identityBaseUrl,
    Duration connectTimeout,
    Duration readTimeout
) {}
