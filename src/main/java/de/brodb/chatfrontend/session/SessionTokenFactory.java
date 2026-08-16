package de.brodb.chatfrontend.session;

/**
 * Turns credentials into the bearer token sent onward to agents and tools.
 *
 * <p>The point of this interface is that the token's shape is not this
 * application's business. The first implementation derives it from the
 * credentials directly; the real one will be a JWT issued elsewhere, and
 * swapping them should touch nothing but the bean definition.
 */
public interface SessionTokenFactory {

    /**
     * @return the token to send as {@code Authorization: Bearer …}
     * @throws InvalidCredentialsException when the credentials are refused
     */
    String createToken(String username, String password, UserType userType);

    /** Credentials were rejected. Surfaces as 401. */
    class InvalidCredentialsException extends RuntimeException {
        public InvalidCredentialsException(String message) {
            super(message);
        }
    }
}
