package de.brodb.chatfrontend.chat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import de.brodb.chatfrontend.engine.ChatEvent;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * Holds in-flight turns so the event stream outlives any single HTTP request
 * (PLAN.md §9). The turn lives here, not in the connection — which is what lets
 * a client reload the page or lose its connection and re-attach to a running
 * turn.
 */
@Component
public class TurnRegistry {

    private static final Logger log = LoggerFactory.getLogger(TurnRegistry.class);

    /**
     * Replay so a client attaching after {@code POST /turns} — or re-attaching
     * after a dropped connection — still sees the whole message. Bounded,
     * because an unbounded replay of a long turn is a memory leak.
     */
    private static final int REPLAY_CAPACITY = 4096;

    /** How long a finished turn stays attachable before it is evicted. */
    private static final Duration RETENTION = Duration.ofMinutes(5);

    private final Map<UUID, Turn> turns = new ConcurrentHashMap<>();

    public Turn create(UUID conversationId) {
        var turn = new Turn(UUID.randomUUID(), conversationId,
                Sinks.many().replay().limit(REPLAY_CAPACITY));
        turns.put(turn.id(), turn);
        return turn;
    }

    public Optional<Turn> find(UUID turnId) {
        return Optional.ofNullable(turns.get(turnId));
    }

    /**
     * Cancels the engine subscription. The turn is not removed — the partial
     * response still has to be persisted and the client still has to see the
     * terminal event.
     */
    public boolean cancel(UUID turnId) {
        var turn = turns.get(turnId);
        if (turn == null) {
            return false;
        }
        turn.cancel();
        return true;
    }

    /**
     * Cancels every in-flight turn belonging to a conversation. Called before
     * the conversation is deleted: otherwise the running turn tries to insert
     * its assistant message against a row that no longer exists and dies on a
     * foreign key violation.
     */
    public void cancelByConversation(UUID conversationId) {
        turns.values().stream()
                .filter(turn -> turn.conversationId().equals(conversationId))
                .filter(turn -> turn.finishedAt() == null)
                .forEach(Turn::cancel);
    }

    /** Evicts turns that finished long enough ago that nobody will re-attach. */
    @Scheduled(fixedDelay = 60_000)
    void evictFinished() {
        var cutoff = Instant.now().minus(RETENTION);
        turns.values().removeIf(turn -> {
            var finishedAt = turn.finishedAt();
            boolean evict = finishedAt != null && finishedAt.isBefore(cutoff);
            if (evict) {
                log.debug("Evicting finished turn {}", turn.id());
            }
            return evict;
        });
    }

    /** One in-flight turn and its event stream. */
    public static final class Turn {

        private final UUID id;
        private final UUID conversationId;
        private final Sinks.Many<ChatEvent> sink;
        private final AtomicReference<Disposable> subscription = new AtomicReference<>();
        private final AtomicReference<Instant> finishedAt = new AtomicReference<>();
        private volatile boolean cancelled;

        private Turn(UUID id, UUID conversationId, Sinks.Many<ChatEvent> sink) {
            this.id = id;
            this.conversationId = conversationId;
            this.sink = sink;
        }

        public UUID id() {
            return id;
        }

        public UUID conversationId() {
            return conversationId;
        }

        public Flux<ChatEvent> events() {
            return sink.asFlux();
        }

        public boolean isCancelled() {
            return cancelled;
        }

        Instant finishedAt() {
            return finishedAt.get();
        }

        void attach(Disposable subscription) {
            this.subscription.set(subscription);
        }

        /**
         * Emits into the stream. A failed emission means the bounded buffer
         * overflowed, which would silently corrupt the rendered message — so it
         * is logged loudly rather than swallowed (PLAN.md §9).
         */
        public void emit(ChatEvent event) {
            var result = sink.tryEmitNext(event);
            if (result.isFailure()) {
                log.error("Dropped {} on turn {}: {}", event.getClass().getSimpleName(), id, result);
            }
        }

        public void complete() {
            finishedAt.compareAndSet(null, Instant.now());
            sink.tryEmitComplete();
        }

        void cancel() {
            cancelled = true;
            var current = subscription.get();
            if (current != null && !current.isDisposed()) {
                current.dispose();
            }
        }
    }
}
