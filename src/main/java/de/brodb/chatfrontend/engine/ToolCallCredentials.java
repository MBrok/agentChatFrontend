package de.brodb.chatfrontend.engine;

import java.util.Optional;

/**
 * Carries the caller's bearer token from the turn to the outgoing tool request.
 *
 * <p>A thread-local, which needs justifying. The MCP client builds its requests
 * deep inside the SDK, and neither {@code McpClient.SyncSpec} nor the tool
 * callback offers a way to pass something through per call — the sync client
 * takes a context supplier, but only via a constructor the builder does not
 * expose.
 *
 * <p>What makes it sound rather than merely convenient is where it is set:
 * {@link ObservingToolCallback} wraps every tool call and delegates
 * synchronously, so the value is established on exactly the thread that then
 * performs the HTTP request, and removed again before that thread is released.
 * No value survives a call, and no call sees another's.
 */
public final class ToolCallCredentials {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private ToolCallCredentials() {
    }

    /** Empty when the caller is anonymous — then no header is sent at all. */
    public static Optional<String> bearerToken() {
        return Optional.ofNullable(CURRENT.get());
    }

    /**
     * @param token null for anonymous
     * @return a handle that must be closed on the same thread
     */
    public static Scope with(String token) {
        String previous = CURRENT.get();
        if (token == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(token);
        }
        return () -> {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        };
    }

    /** Restores what was there before; {@link AutoCloseable} without the checked exception. */
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
