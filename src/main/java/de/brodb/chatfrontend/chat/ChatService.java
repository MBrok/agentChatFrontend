package de.brodb.chatfrontend.chat;

import java.util.List;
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
import de.brodb.chatfrontend.persistence.MessageEntity;
import de.brodb.chatfrontend.persistence.MessageRepository;
import de.brodb.chatfrontend.persistence.MessageRole;
import reactor.core.publisher.SignalType;
import reactor.core.scheduler.Schedulers;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private static final String OWNER = "local";
    private static final int TITLE_MAX = 60;

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final TurnRegistry turnRegistry;
    private final ChatEngine directEngine;
    private final ChatMemory chatMemory;
    private final ExecutorService turnExecutor;
    private final TransactionTemplate transactionTemplate;

    public ChatService(ConversationRepository conversations,
                       MessageRepository messages,
                       TurnRegistry turnRegistry,
                       ChatEngine directEngine,
                       ChatMemory chatMemory,
                       ExecutorService turnExecutor,
                       TransactionTemplate transactionTemplate) {
        this.conversations = conversations;
        this.messages = messages;
        this.turnRegistry = turnRegistry;
        this.directEngine = directEngine;
        this.chatMemory = chatMemory;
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
    public TurnRegistry.Turn startTurn(UUID conversationId, String userText, ModelCredential credential) {
        var conversation = getConversation(conversationId);

        transactionTemplate.executeWithoutResult(status -> {
            int seq = messages.nextSeq(conversationId);
            messages.save(new MessageEntity(conversationId, seq, MessageRole.USER, userText));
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

        var subscription = directEngine.stream(new ChatTurn(turn.id(), conversationId, userText, credential))
                .subscribeOn(Schedulers.fromExecutorService(turnExecutor))
                .doOnNext(event -> accumulate(event, buffer, messageId, finishReason))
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
                        turn.emit(new ChatEvent.MessageEnd(
                                messageId.get() == null ? UUID.randomUUID().toString() : messageId.get(),
                                "cancelled"));
                    }
                    persistAssistantMessage(conversationId, buffer.toString(), finishReason.get());
                    turn.complete();
                })
                .subscribe(turn::emit,
                        error -> log.error("Unhandled error on turn {}", turn.id(), error));

        turn.attach(subscription);
        return turn;
    }

    public boolean cancelTurn(UUID turnId) {
        return turnRegistry.cancel(turnId);
    }

    // ------------------------------------------------------------------ helpers

    private void accumulate(ChatEvent event,
                            StringBuilder buffer,
                            AtomicReference<String> messageId,
                            AtomicReference<String> finishReason) {
        switch (event) {
            case ChatEvent.MessageStart start -> messageId.set(start.messageId());
            case ChatEvent.TextDelta delta -> buffer.append(delta.text());
            case ChatEvent.MessageEnd end -> finishReason.set(end.finishReason());
            default -> {
                // Nothing else contributes to the persisted message in phase 1.
            }
        }
    }

    private void persistAssistantMessage(UUID conversationId, String text, String finishReason) {
        if (text.isEmpty()) {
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
