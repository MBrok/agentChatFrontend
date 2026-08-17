package de.brodb.chatfrontend.engine.a2a;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.a2aproject.sdk.A2A;
import org.a2aproject.sdk.client.Client;
import org.a2aproject.sdk.client.ClientEvent;
import org.a2aproject.sdk.client.MessageEvent;
import org.a2aproject.sdk.client.TaskEvent;
import org.a2aproject.sdk.client.TaskUpdateEvent;
import org.a2aproject.sdk.client.transport.jsonrpc.JSONRPCTransport;
import org.a2aproject.sdk.client.transport.spi.interceptors.ClientCallContext;
import org.a2aproject.sdk.client.transport.jsonrpc.JSONRPCTransportConfigBuilder;
import org.a2aproject.sdk.spec.Message;
import org.a2aproject.sdk.spec.Task;
import org.a2aproject.sdk.spec.TextPart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import de.brodb.chatfrontend.agents.A2aAgentService;
import de.brodb.chatfrontend.engine.ChatEngine;
import de.brodb.chatfrontend.engine.ChatEvent;
import de.brodb.chatfrontend.engine.ChatMode;
import de.brodb.chatfrontend.engine.ChatTurn;
import de.brodb.chatfrontend.persistence.ArtifactEntity;
import de.brodb.chatfrontend.persistence.ArtifactRepository;
import de.brodb.chatfrontend.persistence.ConversationRepository;
import org.springframework.transaction.support.TransactionTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;

/**
 * A2A mode: pure delegation (PLAN.md §6).
 *
 * <p>No local model call. The turn is forwarded to a remote agent and its
 * events are mapped onto the same {@link ChatEvent} protocol the direct engine
 * uses, which is what keeps the frontend from forking into two renderers.
 */
@Component
public class A2aChatEngine implements ChatEngine {

    private static final Logger log = LoggerFactory.getLogger(A2aChatEngine.class);

    private final A2aAgentService agentService;
    private final ConversationRepository conversations;
    private final ArtifactRepository artifacts;
    private final TransactionTemplate transactionTemplate;

    public A2aChatEngine(A2aAgentService agentService, ConversationRepository conversations,
                         ArtifactRepository artifacts, TransactionTemplate transactionTemplate) {
        this.agentService = agentService;
        this.conversations = conversations;
        this.artifacts = artifacts;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public ChatMode mode() {
        return ChatMode.A2A;
    }

    @Override
    public Flux<ChatEvent> stream(ChatTurn turn) {
        String messageId = UUID.randomUUID().toString();

        return Flux.<ChatEvent>create(emitter -> {
            emitter.next(new ChatEvent.MessageStart(messageId));

            var conversation = conversations.findById(turn.conversationId()).orElse(null);
            if (conversation == null || conversation.getA2aAgentId() == null) {
                emitter.next(new ChatEvent.Failure("a2a_no_agent",
                        "Für diese Unterhaltung ist kein A2A-Agent ausgewählt."));
                emitter.complete();
                return;
            }

            try {
                var agent = agentService.get(conversation.getA2aAgentId());
                var card = agentService.cardFor(agent);

                // Streaming is used automatically when both sides advertise it,
                // and falls back to a single response otherwise. The UI must
                // cope with both, which it does by rendering task status when no
                // token stream arrives.
                var lastTask = new AtomicReference<Task>();

                java.util.function.BiConsumer<ClientEvent, org.a2aproject.sdk.spec.AgentCard>
                        consumer = (event, ignored) ->
                                map(event, emitter, lastTask, turn.conversationId());

                var client = Client.builder(card)
                        // Without a transport the client compiles but cannot
                        // reach anything.
                        .withTransport(JSONRPCTransport.class, new JSONRPCTransportConfigBuilder())
                        .addConsumer(consumer)
                        .streamingErrorHandler(error -> {
                            log.warn("A2A stream failed for agent {}", agent.getName(), error);
                            emitter.next(new ChatEvent.Failure("a2a_stream", describe(error)));
                        })
                        .build();

                // Unlike MCP, the A2A client takes headers per call, so no
                // thread-local is needed here. Null when anonymous — then no
                // Authorization header is built at all.
                var callContext = turn.bearerToken() == null ? null
                        : new ClientCallContext(java.util.Map.of(),
                                java.util.Map.of("Authorization", "Bearer " + turn.bearerToken()));

                // The consumer has to be passed here as well: an empty list
                // overrides the one registered on the builder, and the response
                // is then silently dropped.
                client.sendMessage(A2A.toUserMessage(turn.userText()), List.of(consumer), null,
                        callContext);

                // Follow-up turns continue the same task instead of starting a
                // new one; this is what makes A2A conversations feel continuous.
                var finished = lastTask.get();
                if (finished != null) {
                    persistTaskIds(turn.conversationId(), finished);
                }

                emitter.next(new ChatEvent.MessageEnd(messageId,
                        finished == null || finished.status() == null ? "stop"
                                : String.valueOf(finished.status().state())));
            } catch (Exception e) {
                log.warn("A2A turn {} failed", turn.turnId(), e);
                emitter.next(new ChatEvent.Failure("a2a_error", describe(e)));
            } finally {
                emitter.complete();
            }
        });
    }

    /** Maps one A2A client event onto the shared protocol. */
    private void map(ClientEvent event, FluxSink<ChatEvent> emitter,
                     AtomicReference<Task> lastTask, UUID conversationId) {
        switch (event) {
            case MessageEvent messageEvent -> emitText(messageEvent.getMessage(), emitter);
            case TaskEvent taskEvent -> {
                lastTask.set(taskEvent.getTask());
                emitTask(taskEvent.getTask(), emitter, conversationId);
            }
            case TaskUpdateEvent updateEvent -> {
                lastTask.set(updateEvent.getTask());
                emitTask(updateEvent.getTask(), emitter, conversationId);
            }
            default -> log.debug("Ignoring unmapped A2A event {}", event.getClass().getSimpleName());
        }
    }

    private void emitTask(Task task, FluxSink<ChatEvent> emitter) {
        emitTask(task, emitter, null);
    }

    private void emitTask(Task task, FluxSink<ChatEvent> emitter, UUID conversationId) {
        if (task == null) {
            return;
        }
        if (task.status() != null && task.status().state() != null) {
            emitter.next(new ChatEvent.TaskStatus(task.id(), String.valueOf(task.status().state())));
        }
        if (task.artifacts() != null) {
            for (var artifact : task.artifacts()) {
                String name = artifact.name() == null ? artifact.artifactId() : artifact.name();
                String text = artifact.parts().stream()
                        .filter(TextPart.class::isInstance)
                        .map(TextPart.class::cast)
                        .map(TextPart::text)
                        .collect(java.util.stream.Collectors.joining());

                // Stored so the chip has something to link to. Without this the
                // artifact existed only for the length of the stream.
                UUID stored = conversationId == null ? null : store(conversationId, name, text);

                emitter.next(new ChatEvent.Artifact(
                        stored == null ? artifact.artifactId() : stored.toString(),
                        name,
                        "text/plain",
                        stored == null ? null : "/api/artifacts/" + stored));

                // Also surfaced as text: an artifact often carries the answer
                // itself, and a download chip alone would hide it.
                if (!text.isEmpty()) {
                    emitter.next(new ChatEvent.TextDelta(text));
                }
            }
        }
        if (task.status() != null && task.status().message() != null) {
            emitText(task.status().message(), emitter);
        }
    }

    private void emitText(Message message, FluxSink<ChatEvent> emitter) {
        if (message == null || message.parts() == null) {
            return;
        }
        message.parts().stream()
                .filter(TextPart.class::isInstance)
                .map(TextPart.class::cast)
                .forEach(part -> emitter.next(new ChatEvent.TextDelta(part.text())));
    }

    /** Own transaction: this runs on the streaming thread, outside any. */
    private UUID store(UUID conversationId, String name, String text) {
        try {
            return transactionTemplate.execute(status -> artifacts.save(new ArtifactEntity(
                    conversationId, name, "text/plain",
                    text.getBytes(java.nio.charset.StandardCharsets.UTF_8))).getId());
        } catch (RuntimeException e) {
            log.warn("Could not store artifact {}", name, e);
            return null;
        }
    }

    private void persistTaskIds(UUID conversationId, Task task) {
        conversations.findById(conversationId).ifPresent(conversation -> {
            conversation.setA2aTaskId(task.id());
            conversation.setA2aContextId(task.contextId());
            conversations.save(conversation);
        });
    }

    private static String describe(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null || message.isBlank()
                ? root.getClass().getSimpleName()
                : root.getClass().getSimpleName() + ": " + message;
    }
}
