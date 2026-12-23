package com.ridei.identity.infrastructure.adapter.out.security;

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Optional;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.ridei.identity.domain.port.out.ServiceClientRegistryPort;

/**
 * Llegeix {@code identity.service-clients.<clientId>.public-key} (base64 X.509 EC P-256).
 * Un client sense clau configurada (o amb la clau buida) no existeix.
 */
@Component
public class ConfiguredServiceClientRegistry implements ServiceClientRegistryPort {

    private final Environment environment;

    public ConfiguredServiceClientRegistry(Environment environment) {
        this.environment = environment;
    }

    @Override
    public Optional<PublicKey> publicKeyOf(String clientId) {
        if (clientId == null || !clientId.matches("[a-z0-9-]{1,64}")) return Optional.empty();
        String base64 = environment.getProperty("identity.service-clients." + clientId + ".public-key");
        if (base64 == null || base64.isBlank()) return Optional.empty();
        try {
            byte[] bytes = Base64.getDecoder().decode(base64.trim());
            return Optional.of(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(bytes)));
        } catch (Exception e) {
            throw new IllegalStateException("Invalid public key for service client " + clientId, e);
        }
    }
}
