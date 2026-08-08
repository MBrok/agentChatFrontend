package de.brodb.chatfrontend.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Component;

/**
 * Encrypts secrets at rest (PLAN.md §7). No authentication does not mean
 * plaintext bearer tokens in the database.
 *
 * <p>The key comes from {@code APP_SECRET_KEY} and has no default. Rather than
 * refusing to start without it — which would block every feature over a secret
 * nobody has stored yet — this fails at the moment a secret is actually written
 * or read. Servers configured without headers therefore work with no key set at
 * all, and the failure, when it comes, names the missing variable.
 *
 * <p>The salt is not secret; it only has to be stable, since changing it makes
 * existing ciphertext unreadable.
 */
@Component
public class SecretCipher {

    private static final Logger log = LoggerFactory.getLogger(SecretCipher.class);

    /** Stable application salt. Changing this orphans every stored secret. */
    private static final String SALT = "5c1f7a93b2e64d08";

    private final TextEncryptor encryptor;

    SecretCipher(@Value("${APP_SECRET_KEY:}") String secretKey) {
        if (secretKey == null || secretKey.isBlank()) {
            this.encryptor = null;
            log.warn("APP_SECRET_KEY is not set. MCP servers can be configured, but saving "
                    + "one with headers will fail until it is.");
        } else {
            this.encryptor = Encryptors.delux(secretKey, SALT);
        }
    }

    public boolean isAvailable() {
        return encryptor != null;
    }

    /** Returns null for null or blank input, so an absent secret stays absent. */
    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) {
            return null;
        }
        return require().encrypt(plaintext);
    }

    public String decrypt(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return null;
        }
        try {
            return require().decrypt(ciphertext);
        } catch (SecretKeyUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            // Wrong key, or a salt change. Say so plainly: the alternative is a
            // padding error that looks like data corruption.
            throw new SecretKeyUnavailableException(
                    "Gespeichertes Geheimnis kann nicht entschluesselt werden — "
                            + "APP_SECRET_KEY passt nicht zu den abgelegten Daten.", e);
        }
    }

    private TextEncryptor require() {
        if (encryptor == null) {
            throw new SecretKeyUnavailableException(
                    "APP_SECRET_KEY ist nicht gesetzt. Ohne diesen Schluessel koennen "
                            + "keine Geheimnisse gespeichert oder gelesen werden.");
        }
        return encryptor;
    }
}
