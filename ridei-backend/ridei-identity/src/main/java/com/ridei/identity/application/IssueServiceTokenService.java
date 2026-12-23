package com.ridei.identity.application;

import java.security.PublicKey;
import java.time.Duration;

import com.ridei.identity.application.port.in.IssueServiceTokenUseCase;
import com.ridei.identity.domain.exception.InvalidServiceCredentialsException;
import com.ridei.identity.domain.port.out.JwtPort;
import com.ridei.identity.domain.port.out.ServiceClientRegistryPort;

/**
 * Emet el token de servei (C§1.5). El servei s'autentica amb una asserció de client
 * ({@code private_key_jwt}, decisió D1 del pla): un JWT ES256 signat amb la seva clau privada,
 * amb {@code iss = sub = clientId}, {@code aud = ridei-identity} i una vida màxima de 60 s.
 * Identity el verifica amb la clau pública configurada del client. Cap secret simètric.
 * No escriu res: sense {@code @Transactional}.
 */
public class IssueServiceTokenService implements IssueServiceTokenUseCase {

    static final String AUDIENCE = "ridei-identity";
    static final Duration MAX_ASSERTION_LIFETIME = Duration.ofSeconds(60);

    private final JwtPort jwt;
    private final ServiceClientRegistryPort clients;
    private final Duration tokenTtl;

    public IssueServiceTokenService(JwtPort jwt, ServiceClientRegistryPort clients, Duration tokenTtl) {
        this.jwt = jwt;
        this.clients = clients;
        this.tokenTtl = tokenTtl;
    }

    @Override
    public ServiceToken issue(IssueServiceTokenCommand command) {
        String assertion = command.clientAssertion();
        if (assertion == null || assertion.isBlank()) throw invalid();

        String clientId = jwt.peekClientAssertionIssuer(assertion).orElseThrow(IssueServiceTokenService::invalid);
        PublicKey key = clients.publicKeyOf(clientId).orElseThrow(IssueServiceTokenService::invalid);
        if (!jwt.verifyClientAssertion(assertion, key, clientId, AUDIENCE, MAX_ASSERTION_LIFETIME)) {
            throw invalid();
        }
        return new ServiceToken(jwt.generateServiceToken(clientId, tokenTtl), tokenTtl.toSeconds());
    }

    private static InvalidServiceCredentialsException invalid() {
        return new InvalidServiceCredentialsException("Invalid service credentials");
    }
}
