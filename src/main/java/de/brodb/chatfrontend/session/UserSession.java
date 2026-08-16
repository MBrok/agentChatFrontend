package de.brodb.chatfrontend.session;

import java.time.Instant;

/**
 * A signed-in user, held in memory only.
 *
 * <p>Not a record: the generated {@code toString} would print the token, and
 * this travels through logs.
 */
public final class UserSession {

    private final String id;
    private final String username;
    private final UserType userType;
    private final String bearerToken;
    private final Instant createdAt;

    UserSession(String id, String username, UserType userType, String bearerToken) {
        this.id = id;
        this.username = username;
        this.userType = userType;
        this.bearerToken = bearerToken;
        this.createdAt = Instant.now();
    }

    public String id() {
        return id;
    }

    public String username() {
        return username;
    }

    public UserType userType() {
        return userType;
    }

    /** Sent as {@code Authorization: Bearer …} to agents and tools. */
    public String bearerToken() {
        return bearerToken;
    }

    public Instant createdAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return "UserSession[" + username + ", " + userType + "]";
    }
}
