package de.brodb.chatfrontend.session;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Signed-in sessions, in memory only.
 *
 * <p>Deliberately not persisted: a restart must force everyone to sign in
 * again (PLAN.md §13). Storing them would also mean storing bearer tokens at
 * rest, which is exactly what the model key already avoids.
 */
@Component
public class SessionRegistry {

    private static final Logger log = LoggerFactory.getLogger(SessionRegistry.class);

    private final Map<String, UserSession> sessions = new ConcurrentHashMap<>();
    private final SessionTokenFactory tokenFactory;

    public SessionRegistry(SessionTokenFactory tokenFactory) {
        this.tokenFactory = tokenFactory;
    }

    public UserSession signIn(String username, String password, UserType userType) {
        String token = tokenFactory.createToken(username, password, userType);
        var session = new UserSession(UUID.randomUUID().toString(), username, userType, token);
        sessions.put(session.id(), session);
        log.info("Signed in {} as {}", username, userType);
        return session;
    }

    public Optional<UserSession> find(String sessionId) {
        return sessionId == null ? Optional.empty() : Optional.ofNullable(sessions.get(sessionId));
    }

    public void signOut(String sessionId) {
        var removed = sessionId == null ? null : sessions.remove(sessionId);
        if (removed != null) {
            log.info("Signed out {}", removed.username());
        }
    }

    /** Anonymous is the absence of a session, so this is not an error case. */
    public Optional<String> bearerTokenFor(String sessionId) {
        return find(sessionId).map(UserSession::bearerToken);
    }
}
