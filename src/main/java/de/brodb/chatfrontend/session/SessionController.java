package de.brodb.chatfrontend.session;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Signing in and out. Anonymous use needs no call here at all — it is simply
 * the absence of a session.
 */
@RestController
@RequestMapping("/api/session")
public class SessionController {

    /** Identifies the session. The bearer token itself never leaves the server. */
    public static final String SESSION_HEADER = "X-Session-Id";

    private final SessionRegistry sessions;

    SessionController(SessionRegistry sessions) {
        this.sessions = sessions;
    }

    public record SignInRequest(@NotBlank String username,
                                @NotBlank String password,
                                @NotNull UserType userType) {
    }

    /**
     * @param bearerToken deliberately absent: the client holds the session id
     *                    and never sees the token it stands for
     */
    public record SessionView(String sessionId, String username, UserType userType,
                              Instant createdAt) {

        static SessionView of(UserSession session) {
            return new SessionView(session.id(), session.username(), session.userType(),
                    session.createdAt());
        }
    }

    @PostMapping
    public SessionView signIn(@RequestBody @Valid SignInRequest request) {
        return SessionView.of(
                sessions.signIn(request.username(), request.password(), request.userType()));
    }

    /** 404 after a restart, which is what forces a fresh sign-in. */
    @GetMapping
    public SessionView current(@RequestHeader(name = SESSION_HEADER, required = false) String id) {
        return sessions.find(id)
                .map(SessionView::of)
                .orElseThrow(() -> new java.util.NoSuchElementException("Keine Sitzung"));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signOut(@RequestHeader(name = SESSION_HEADER, required = false) String id) {
        sessions.signOut(id);
    }
}
