package com.ridei.sessions.infrastructure.adapter.out.http;

/**
 * La capçalera {@code Authorization} amb què sessions crida un altre servei (pla §0bis): la del
 * pilot ({@link #rider()}, en una petició seva) o el token de servei ({@code ServiceTokenClient},
 * en segon pla).
 */
@FunctionalInterface
public interface AuthorizationSupplier {

    String authorizationHeader();

    /**
     * {@code true}: és el token del pilot reenviat, i un 401 de l'altre servei és el 401 del pilot.
     * {@code false} (token de servei): un 401 o 403 és una avaria nostra i es respon 503 (C§3).
     */
    default boolean forwardsRiderToken() {
        return false;
    }

    static AuthorizationSupplier rider() {
        return rider(CurrentBearerToken::authorizationHeader);
    }

    static AuthorizationSupplier rider(java.util.function.Supplier<String> header) {
        return new AuthorizationSupplier() {
            @Override
            public String authorizationHeader() {
                return header.get();
            }

            @Override
            public boolean forwardsRiderToken() {
                return true;
            }
        };
    }
}
