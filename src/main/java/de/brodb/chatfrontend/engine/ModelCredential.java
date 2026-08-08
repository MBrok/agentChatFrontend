package de.brodb.chatfrontend.engine;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Objects;

/**
 * A user-supplied model API key.
 *
 * <p>Deliberately not a record: a record's generated {@code toString} prints
 * every component, and this one ends up inside {@link ChatTurn}, which is
 * logged. The key is only ever readable through {@link #value()}.
 */
public final class ModelCredential {

    private final String value;
    private final String fingerprint;

    public ModelCredential(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Model credential must not be blank");
        }
        this.value = value;
        this.fingerprint = fingerprintOf(value);
    }

    public String value() {
        return value;
    }

    /**
     * Stable, non-reversible identifier. Used as the cache key and in logs, so
     * that two sessions with different keys are distinguishable without the key
     * itself ever being written down.
     */
    public String fingerprint() {
        return fingerprint;
    }

    private static String fingerprintOf(String value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ModelCredential c && value.equals(c.value);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(value);
    }

    @Override
    public String toString() {
        return "ModelCredential[" + fingerprint + "]";
    }
}
