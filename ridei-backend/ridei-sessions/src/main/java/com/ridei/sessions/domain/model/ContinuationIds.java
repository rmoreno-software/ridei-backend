package com.ridei.sessions.domain.model;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * Ids de les sessions de continuació (R63, pla §0.9): UUID <b>v5</b> (SHA-1, RFC 4122) d'un espai
 * de noms fix i el text {@code "{sessionId}/continuation/{n}"}. Així un reintent de la pujada
 * genera els mateixos ids. No es fa servir {@code UUID.nameUUIDFromBytes}, que és v3 (MD5).
 */
public final class ContinuationIds {

    /** Espai de noms de les continuacions de Ridei. No s'ha de canviar mai. */
    public static final UUID NAMESPACE = UUID.fromString("a3e1c6b2-6d0f-4f3e-9b57-2c1d8e4f7a90");

    private ContinuationIds() {}

    /** Id del tros {@code n} (n ≥ 1) de la sessió {@code sessionId}. */
    public static SessionId of(SessionId sessionId, int n) {
        if (n < 1) throw new IllegalArgumentException("Continuation numbers start at 1");
        return new SessionId(v5(NAMESPACE, sessionId.value() + "/continuation/" + n));
    }

    public static UUID v5(UUID namespace, String name) {
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(ByteBuffer.allocate(16).putLong(namespace.getMostSignificantBits()).putLong(namespace.getLeastSignificantBits()).array());
            byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
            hash[6] = (byte) ((hash[6] & 0x0f) | 0x50);
            hash[8] = (byte) ((hash[8] & 0x3f) | 0x80);
            ByteBuffer bytes = ByteBuffer.wrap(hash, 0, 16);
            return new UUID(bytes.getLong(), bytes.getLong());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is not available", e);
        }
    }
}
