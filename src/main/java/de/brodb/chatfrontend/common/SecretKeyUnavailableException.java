package de.brodb.chatfrontend.common;

/**
 * A secret had to be encrypted or decrypted, but the key is missing or wrong.
 *
 * <p>A configuration problem rather than a bug, so it is reported with an
 * actionable message instead of a bare 500.
 */
public class SecretKeyUnavailableException extends RuntimeException {

    public SecretKeyUnavailableException(String message) {
        super(message);
    }

    public SecretKeyUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
