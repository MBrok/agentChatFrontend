package de.brodb.chatfrontend.engine.direct;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Component;

import de.brodb.chatfrontend.engine.ChatEngine;
import de.brodb.chatfrontend.engine.ChatEvent;
import de.brodb.chatfrontend.engine.ChatMode;
import de.brodb.chatfrontend.engine.ChatTurn;
import reactor.core.publisher.Flux;

/**
 * Direct mode: this app calls the model itself (PLAN.md §5).
 *
 * <p>Phase 1 has no tools — the point of this phase is to prove the streaming
 * spine. Tool callbacks arrive in phase 3, per turn rather than as defaults.
 */
@Component
public class DirectChatEngine implements ChatEngine {

    private final ChatClientFactory chatClientFactory;
    private final ChatMemory chatMemory;

    public DirectChatEngine(ChatClientFactory chatClientFactory, ChatMemory chatMemory) {
        this.chatClientFactory = chatClientFactory;
        this.chatMemory = chatMemory;
    }

    @Override
    public ChatMode mode() {
        return ChatMode.DIRECT;
    }

    @Override
    public Flux<ChatEvent> stream(ChatTurn turn) {
        String messageId = UUID.randomUUID().toString();
        var finishReason = new AtomicReference<>("stop");
        var usage = new AtomicReference<ChatEvent.Usage>();

        // Resolved per turn: the key belongs to the caller, not to the process.
        Flux<ChatEvent> body = chatClientFactory.forCredential(turn.credential())
                .prompt()
                .user(turn.userText())
                .advisors(a -> a
                        .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                        // Mandatory whenever a memory advisor is attached:
                        // omitting it throws IllegalArgumentException at request
                        // time.
                        .param(ChatMemory.CONVERSATION_ID, turn.conversationId().toString()))
                .stream()
                // chatResponse(), not content(), so usage and finish reasons
                // come through alongside the text.
                .chatResponse()
                .flatMapIterable(response -> {
                    List<ChatEvent> events = new ArrayList<>(1);

                    var generation = response.getResult();
                    if (generation != null) {
                        var output = generation.getOutput();
                        if (output != null && output.getText() != null && !output.getText().isEmpty()) {
                            events.add(new ChatEvent.TextDelta(output.getText()));
                        }
                        var generationMetadata = generation.getMetadata();
                        if (generationMetadata != null) {
                            String reason = generationMetadata.getFinishReason();
                            // Spring AI reports "_UNKNOWN" for the many streaming
                            // chunks that carry no finish reason. Taking it
                            // verbatim overwrites the real reason from the final
                            // chunk, so only genuine values are kept.
                            if (reason != null && !reason.isBlank() && !"_UNKNOWN".equals(reason)) {
                                finishReason.set(reason);
                            }
                        }
                    }

                    var metadata = response.getMetadata();
                    if (metadata != null && metadata.getUsage() != null) {
                        var u = metadata.getUsage();
                        if (u.getPromptTokens() != null && u.getCompletionTokens() != null) {
                            usage.set(new ChatEvent.Usage(u.getPromptTokens(), u.getCompletionTokens()));
                        }
                    }

                    return events;
                });

        // Deferred so the accumulated finish reason and usage are read after the
        // body completes, not when the pipeline is assembled.
        Flux<ChatEvent> tail = Flux.defer(() -> {
            List<ChatEvent> events = new ArrayList<>(2);
            var collected = usage.get();
            if (collected != null) {
                events.add(collected);
            }
            events.add(new ChatEvent.MessageEnd(messageId, finishReason.get()));
            return Flux.fromIterable(events);
        });

        return Flux.concat(Flux.just(new ChatEvent.MessageStart(messageId)), body, tail);
    }
}
