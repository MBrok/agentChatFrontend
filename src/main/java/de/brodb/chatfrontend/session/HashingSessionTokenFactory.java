package de.brodb.chatfrontend.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * First cut: the token is the username and a SHA-256 of the password.
 *
 * <p>Explicitly a placeholder. It authenticates nobody — any password produces
 * a token, because the deciding side lives elsewhere and does not exist yet.
 * It exists so the plumbing can be built and tested end to end before the real
 * issuer arrives, and so that arriving is a bean swap.
 *
 * <p>Registered in {@link SessionConfig} behind {@code @ConditionalOnMissingBean},
 * so a real factory replaces this one without deleting it. That annotation only
 * works on {@code @Bean} methods — on a scanned {@code @Component} it silently
 * registers nothing, which is how this was wrong the first time.
 */
public class HashingSessionTokenFactory implements SessionTokenFactory {

    @Override
    public String createToken(String username, String password, UserType userType) {
        if (username == null || username.isBlank()) {
            throw new InvalidCredentialsException("Benutzername fehlt");
        }
        if (password == null || password.isEmpty()) {
            throw new InvalidCredentialsException("Passwort fehlt");
        }
        return username + ":" + sha256(password);
    }

    private static String sha256(String value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
