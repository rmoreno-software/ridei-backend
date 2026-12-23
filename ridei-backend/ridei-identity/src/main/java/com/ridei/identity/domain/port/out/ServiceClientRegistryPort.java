package com.ridei.identity.domain.port.out;

import java.security.PublicKey;
import java.util.Optional;

/** Clients de servei coneguts (D1): la clau pública amb què verifiquen la seva asserció. */
public interface ServiceClientRegistryPort {
    Optional<PublicKey> publicKeyOf(String clientId);
}
