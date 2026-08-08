package de.brodb.chatfrontend.engine;

import reactor.core.publisher.Flux;

/**
 * One user turn in, a stream of {@link ChatEvent} out.
 *
 * <p>Implementations must not assume anything about the transport: the same
 * stream is consumed by the SSE controller and, in tests, collected directly.
 */
public interface ChatEngine {

    /** The mode this engine serves, matching {@code conversation.mode}. */
    ChatMode mode();

    Flux<ChatEvent> stream(ChatTurn turn);
}
