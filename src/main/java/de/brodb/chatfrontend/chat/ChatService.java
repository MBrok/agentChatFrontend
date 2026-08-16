package de.brodb.chatfrontend.chat;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import de.brodb.chatfrontend.engine.ChatEngine;
import de.brodb.chatfrontend.engine.ChatEvent;
import de.brodb.chatfrontend.engine.ChatMode;
import de.brodb.chatfrontend.engine.ChatTurn;
import de.brodb.chatfrontend.engine.ModelCredential;
import de.brodb.chatfrontend.persistence.ConversationEntity;
import de.brodb.chatfrontend.persistence.ConversationRepository;
import de.brodb.chatfrontend.profiles.ModelProfileService;
import de.brodb.chatfrontend.session.UserSession;
import de.brodb.chatfrontend.persistence.MessageEntity;
import de.brodb.chatfrontend.persistence.MessageRepository;
import de.brodb.chatfrontend.persistence.MessageRole;
import de.brodb.chatfrontend.persistence.ToolInvocationEntity;
import de.brodb.chatfrontend.persistence.ToolInvocationRepository;
import reactor.core.publisher.SignalType;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import reactor.core.scheduler.Schedulers;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private static final String OWNER = "local";
    private static final int TITLE_MAX = 60;

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final TurnRegistry turnRegistry;
    /** Engines by mode. Two beans implement ChatEngine as of phase 4. */
    private final Map<ChatMode, ChatEngine> engines;
    private final ChatMemory chatMemory;
    private final ModelProfileService modelProfiles;
    private final ToolInvocationRepository toolInvocations;
    private final ObjectMapper objectMapper;
    private final ExecutorService turnExecutor;
    private final TransactionTemplate transactionTemplate;

    public ChatService(ConversationRepository conversations,
                       MessageRepository messages,
                       TurnRegistry turnRegistry,
                       List<ChatEngine> chatEngines,
                       ChatMemory chatMemory,
                       ModelProfileService modelProfiles,
                       ToolInvocationRepository toolInvocations,
                       ObjectMapper objectMapper,
                       ExecutorService turnExecutor,
                       TransactionTemplate transactionTemplate) {
        this.conversations = conversations;
        this.messages = messages;
        this.turnRegistry = turnRegistry;
        this.engines = chatEngines.stream()
                .collect(java.util.stream.Collectors.toMap(ChatEngine::mode, e -> e));
        this.chatMemory = chatMemory;
        this.modelProfiles = modelProfiles;
        this.toolInvocations = toolInvocations;
        this.objectMapper = objectMapper;
        this.turnExecutor = turnExecutor;
        this.transactionTemplate = transactionTemplate;
    }

    // ------------------------------------------------------------ conversations

    @Transactional
    public ConversationEntity createConversation(String title) {
        var conversation = new ConversationEntity();
        conversation.setTitle(title);
        conversation.setMode(ChatMode.DIRECT);
        return conversations.save(conversation);
    }

    @Transactional(readOnly = true)
    public List<ConversationEntity> listConversations() {
        return conversations.findByOwnerAndArchivedFalseOrderByUpdatedAtDesc(OWNER);
    }

    @Transactional(readOnly = true)
    public ConversationEntity getConversation(UUID id) {
        return conversations.findById(id)
                .orElseThrow(() -> new NoSuchElementException("No conversation " + id));
    }

    @Transactional(readOnly = true)
    public List<MessageEntity> listMessages(UUID conversationId) {
        return messages.findByConversationIdOrderBySeqAsc(conversationId);
    }

    @Transactional(readOnly = true)
    public List<ToolInvocationEntity> toolInvocationsFor(List<UUID> messageIds) {
        return messageIds.isEmpty() ? List.of()
                : toolInvocations.findByMessageIdInOrderByCreatedAtAsc(messageIds);
    }

    /**
     * Switches a conversation between direct and A2A mode.
     *
     * <p>Changing mode clears the A2A task ids: continuing a remote task after
     * the conversation has been through the local engine would send the agent a
     * history it never saw.
     */
    @Transactional
    public ConversationEntity switchMode(UUID id, ChatMode mode, UUID a2aAgentId) {
        var conversation = getConversation(id);
        if (conversation.getMode() != mode) {
            conversation.setA2aTaskId(null);
            conversation.setA2aContextId(null);
        }
        conversation.setMode(mode);
        conversation.setA2aAgentId(mode == ChatMode.A2A ? a2aAgentId : null);
        conversation.touch();
        return conversations.save(conversation);
    }

    /**
     * Assigns a model profile. Null falls back to the deployment defaults, which
     * is also what happens when the assigned profile is later deleted.
     */
    /**
     * Assigns the agent. Only possible while the conversation is empty: the
     * agent's system prompt and tools shaped everything already said, so
     * swapping it mid-conversation would leave a history the new agent never
     * produced and could not have produced.
     */
    @Transactional
    public ConversationEntity setModelProfile(UUID id, UUID modelProfileId) {
        var conversation = getConversation(id);
        if (!messages.findByConversationIdOrderBySeqAsc(id).isEmpty()) {
            throw new AgentLockedException();
        }
        conversation.setModelProfileId(modelProfileId);
        conversation.touch();
        return conversations.save(conversation);
    }

    /** The conversation has already started; its agent is fixed. */
    public static class AgentLockedException extends RuntimeException {
        public AgentLockedException() {
            super("Der Agent lässt sich nur zu Beginn einer Unterhaltung wählen.");
        }
    }

    @Transactional
    public ConversationEntity rename(UUID id, String title) {
        var conversation = getConversation(id);
        conversation.setTitle(title);
        conversation.touch();
        return conversations.save(conversation);
    }

    /**
     * Cancels any running turn before deleting, so an in-flight turn cannot try
     * to persist its assistant message against a conversation that is already
     * gone.
     */
    public void deleteConversation(UUID id) {
        turnRegistry.cancelByConversation(id);
        transactionTemplate.executeWithoutResult(status -> {
            messages.deleteByConversationId(id);
            conversations.deleteById(id);
        });
        // SPRING_AI_CHAT_MEMORY has no foreign key to `conversation` — it is
        // Spring AI's table, keyed by a plain string. Nothing cascades, so
        // without this the model's context for a deleted conversation stays
        // behind forever and the table only ever grows.
        chatMemory.clear(id.toString());
    }

    // -------------------------------------------------------------------- turns

    /**
     * Persists the user message, then starts the engine on a background thread
     * and returns immediately. The caller gets a turn id to stream from; the
     * turn itself outlives this request.
     */
    public TurnRegistry.Turn startTurn(UUID conversationId, String userText,
                                       ModelCredential credential, UserSession session) {
        var conversation = getConversation(conversationId);

        transactionTemplate.executeWithoutResult(status -> {
            int seq = messages.nextSeq(conversationId);
            messages.save(new MessageEntity(conversationId, seq, MessageRole.USER, userText));
            // Pinned on the first turn only, and only then. A conversation
            // begun anonymously stays anonymous: signing in later must not
            // retroactively attach an identity to answers given without one.
            if (seq == 0 && session != null) {
                conversation.setUserType(session.userType());
            }
            if (conversation.getTitle() == null || conversation.getTitle().isBlank()) {
                conversation.setTitle(deriveTitle(userText));
            }
            conversation.touch();
            conversations.save(conversation);
        });

        var turn = turnRegistry.create(conversationId);
        var buffer = new StringBuilder();
        var messageId = new AtomicReference<String>();
        var finishReason = new AtomicReference<>("stop");
        // Collected as events arrive, then written once the assistant message
        // exists to hang them off.
        var invocations = new LinkedHashMap<String, PendingInvocation>();

        // Tools come from the agent, not the conversation: the system prompt and
        // the tools it can reach are one configuration.
        var serverIds = modelProfiles.mcpServerIds(conversation.getModelProfileId());

        var engine = engines.get(conversation.getMode());
        if (engine == null) {
            throw new IllegalStateException("Keine Engine fuer Modus " + conversation.getMode());
        }

        var subscription = engine.stream(
                        new ChatTurn(turn.id(), conversationId, userText, credential, serverIds,
                                conversation.getModelProfileId(),
                                bearerTokenFor(conversation, session)))
                .subscribeOn(Schedulers.fromExecutorService(turnExecutor))
                .doOnNext(event -> {
                    try {
                        accumulate(event, buffer, messageId, finishReason, invocations);
                    } catch (RuntimeException e) {
                        // Bookkeeping must never kill the turn. Losing a tool
                        // record is bad; losing the user's answer to it is worse.
                        log.warn("Ignoring bookkeeping failure on turn {}", turn.id(), e);
                    }
                })
                // Turn failures into a terminal Failure event rather than an
                // error signal, so the client always sees why a turn stopped.
                .onErrorResume(error -> {
                    log.warn("Turn {} failed", turn.id(), error);
                    finishReason.set("error");
                    return reactor.core.publisher.Flux.just(
                            new ChatEvent.Failure(classify(error), rootMessage(error)));
                })
                // Fires for completion, error and cancellation alike. Losing half
                // a long response to a dropped connection is the worst failure
                // mode in a chat app, so the partial is persisted in every case.
                .doFinally(signal -> {
                    if (signal == SignalType.CANCEL) {
                        finishReason.set("cancelled");
                    }
                    persistAssistantMessage(conversationId, buffer.toString(), finishReason.get(),
                            invocations.values());
                    // Only now: the client treats this as "the answer is ready to
                    // be fetched", and that has to be true when it arrives.
                    turn.emit(new ChatEvent.MessageEnd(
                            messageId.get() == null ? UUID.randomUUID().toString() : messageId.get(),
                            finishReason.get()));
                    turn.complete();
                })
                // MessageEnd is held back here and re-emitted below, after the
                // row is written. The client closes its stream on that event, so
                // forwarding it immediately let the refetch outrun the insert and
                // the finished answer vanished until the next reload.
                .subscribe(event -> {
                            if (!(event instanceof ChatEvent.MessageEnd)) {
                                turn.emit(event);
                            }
                        },
                        error -> log.error("Unhandled error on turn {}", turn.id(), error));

        turn.attach(subscription);
        return turn;
    }

    /**
     * The conversation decides, not the current session.
     *
     * <p>An anonymous conversation sends no token even once its user has signed
     * in — otherwise "anonymous" would describe only how it started, while every
     * tool and agent still learned who was asking.
     *
     * <p>A signed-in conversation whose user has since signed out also sends
     * nothing: there is no token to send, and the pin records what it was, not
     * what it is.
     */
    private static String bearerTokenFor(ConversationEntity conversation, UserSession session) {
        if (conversation.getUserType() == null || session == null) {
            return null;
        }
        if (conversation.getUserType() != session.userType()) {
            // Signed in as the other type than the one this conversation was
            // pinned to. Sending the token would contradict the pin, so it is
            // withheld rather than quietly substituted.
            log.info("Conversation {} is pinned to {} but the session is {}; sending no token",
                    conversation.getId(), conversation.getUserType(), session.userType());
            return null;
        }
        return session.bearerToken();
    }

    public boolean cancelTurn(UUID turnId) {
        return turnRegistry.cancel(turnId);
    }

    // ------------------------------------------------------------------ helpers

    private void accumulate(ChatEvent event,
                            StringBuilder buffer,
                            AtomicReference<String> messageId,
                            AtomicReference<String> finishReason,
                            Map<String, PendingInvocation> invocations) {
        switch (event) {
            case ChatEvent.MessageStart start -> messageId.set(start.messageId());
            case ChatEvent.TextDelta delta -> buffer.append(delta.text());
            case ChatEvent.MessageEnd end -> finishReason.set(end.finishReason());
            case ChatEvent.ToolCall call -> invocations.put(call.id(),
                    new PendingInvocation(call.server(), call.tool(), asObject(call.args())));
            case ChatEvent.ToolResult result -> {
                var pending = invocations.get(result.id());
                if (pending != null) {
                    pending.complete(asObject(result.result()), result.ok(), result.millis());
                }
            }
            default -> {
                // Usage and A2A events do not contribute to the persisted message.
            }
        }
    }

    /**
     * The tool_invocation columns are {@code jsonb} objects. Tool arguments
     * always are; a result need not be — MCP returns a content array — so
     * anything else is wrapped rather than widening the column type.
     *
     * <p>Converted to plain Java values rather than kept as {@code JsonNode}s:
     * Hibernate would otherwise serialise the node objects themselves, which
     * comes out as {@code {"int":true,"naN":false,…}} instead of the value.
     *
     * <p>Note the absence of {@code asString()}: in Jackson 3 that throws on
     * arrays and objects, where Jackson 2 returned an empty string.
     */
    private Map<String, Object> asObject(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return Map.of();
        }
        if (node.isObject()) {
            return objectMapper.convertValue(node, new TypeReference<Map<String, Object>>() {});
        }
        return Map.of("value", objectMapper.convertValue(node, Object.class));
    }

    /** Mutable holder pairing a ToolCall with the ToolResult that follows it. */
    private static final class PendingInvocation {

        private final String serverKey;
        private final String toolName;
        private final Map<String, Object> args;
        private Map<String, Object> result;
        private Boolean ok;
        private Integer durationMs;

        PendingInvocation(String serverKey, String toolName, Map<String, Object> args) {
            this.serverKey = serverKey;
            this.toolName = toolName;
            this.args = args;
        }

        void complete(Map<String, Object> result, boolean ok, long millis) {
            this.result = result;
            this.ok = ok;
            this.durationMs = (int) Math.min(millis, Integer.MAX_VALUE);
        }

        ToolInvocationEntity toEntity(UUID messageId) {
            return new ToolInvocationEntity(messageId, serverKey, toolName, args, result, ok, durationMs);
        }
    }

    private void persistAssistantMessage(UUID conversationId, String text, String finishReason,
                                         Collection<PendingInvocation> invocations) {
        // A turn that only called tools and produced no text still leaves a
        // record worth keeping, so an empty answer is not on its own a reason to
        // skip the write.
        if (text.isEmpty() && invocations.isEmpty()) {
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(status -> {
                // The conversation can be deleted mid-turn. Losing the partial
                // response is the correct outcome then — but it must not surface
                // as a foreign key violation.
                var conversation = conversations.findById(conversationId).orElse(null);
                if (conversation == null) {
                    log.debug("Conversation {} vanished mid-turn; dropping assistant message",
                            conversationId);
                    return;
                }

                int seq = messages.nextSeq(conversationId);
                var message = new MessageEntity(conversationId, seq, MessageRole.ASSISTANT, text);
                message.setFinishReason(finishReason);
                messages.save(message);

                if (!invocations.isEmpty()) {
                    toolInvocations.saveAll(invocations.stream()
                            .map(pending -> pending.toEntity(message.getId()))
                            .toList());
                }

                conversation.touch();
                conversations.save(conversation);
            });
        } catch (RuntimeException e) {
            log.error("Failed to persist assistant message for conversation {}", conversationId, e);
        }
    }

    private static String deriveTitle(String userText) {
        String collapsed = userText.strip().replaceAll("\\s+", " ");
        if (collapsed.length() <= TITLE_MAX) {
            return collapsed;
        }
        return collapsed.substring(0, TITLE_MAX - 1).stripTrailing() + "…";
    }

    /** Stable, machine-readable codes so the UI can react without parsing prose. */
    private static String classify(Throwable error) {
        String name = error.getClass().getSimpleName().toLowerCase();
        if (name.contains("timeout")) {
            return "model_timeout";
        }
        if (name.contains("connect") || name.contains("unknownhost")) {
            return "model_unreachable";
        }
        return "model_error";
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : message;
    }
}
