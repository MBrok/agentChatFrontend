package de.brodb.chatfrontend.engine.direct;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

import de.brodb.chatfrontend.engine.ChatEngine;
import de.brodb.chatfrontend.engine.ChatEvent;
import de.brodb.chatfrontend.engine.ChatMode;
import de.brodb.chatfrontend.engine.ChatTurn;
import de.brodb.chatfrontend.engine.ObservingToolCallback;
import de.brodb.chatfrontend.engine.ToolCallbackSupplier;
import de.brodb.chatfrontend.profiles.ModelProfileService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import tools.jackson.databind.ObjectMapper;

/**
 * Direct mode: this app calls the model itself and runs the tool loop
 * (PLAN.md §5).
 */
@Component
public class DirectChatEngine implements ChatEngine {

    private final ChatClientFactory chatClientFactory;
    private final ChatMemory chatMemory;
    private final ToolCallbackSupplier toolCallbackSupplier;
    private final ObjectMapper objectMapper;
    private final ModelProfileService modelProfiles;

    public DirectChatEngine(ChatClientFactory chatClientFactory,
                            ChatMemory chatMemory,
                            ToolCallbackSupplier toolCallbackSupplier,
                            ObjectMapper objectMapper,
                            ModelProfileService modelProfiles) {
        this.chatClientFactory = chatClientFactory;
        this.chatMemory = chatMemory;
        this.toolCallbackSupplier = toolCallbackSupplier;
        this.objectMapper = objectMapper;
        this.modelProfiles = modelProfiles;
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

        // Tool calls happen inside the model's tool loop, off the response
        // stream. They are published here and merged back in, which is why this
        // sink exists at all.
        Sinks.Many<ChatEvent> toolEvents = Sinks.many().unicast().onBackpressureBuffer();
        List<ToolCallback> callbacks = observedCallbacks(turn, toolEvents);

        // Resolved per turn rather than baked into the cached client: model,
        // temperature and system prompt are properties of the conversation's
        // profile, not of the credential the client was built for.
        var settings = modelProfiles.settingsFor(turn.modelProfileId());

        var request = chatClientFactory.forCredential(turn.credential())
                .prompt()
                .options(OpenAiChatOptions.builder()
                        .model(settings.modelId())
                        .temperature(settings.temperature())
                        .maxTokens(settings.maxTokens()))
                .user(turn.userText())
                .advisors(a -> a
                        .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                        // Mandatory whenever a memory advisor is attached:
                        // omitting it throws IllegalArgumentException at request
                        // time.
                        .param(ChatMemory.CONVERSATION_ID, turn.conversationId().toString()));

        if (settings.hasSystemPrompt()) {
            request = request.system(settings.systemPrompt());
        }

        if (!callbacks.isEmpty()) {
            // Per request, not as defaults: which servers a turn may use is a
            // property of the conversation, not of the client.
            request = request.toolCallbacks(callbacks);
        }

        Flux<ChatEvent> body = request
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
                })
                // Closing the tool sink here is what lets the merge below
                // terminate; the sink has no other completion signal.
                .doFinally(signal -> toolEvents.tryEmitComplete());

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

        return Flux.concat(
                Flux.just(new ChatEvent.MessageStart(messageId)),
                Flux.merge(body, toolEvents.asFlux()),
                tail);
    }

    private List<ToolCallback> observedCallbacks(ChatTurn turn, Sinks.Many<ChatEvent> toolEvents) {
        return toolCallbackSupplier.toolCallbacksFor(turn.mcpServerIds()).stream()
                .map(prefixed -> (ToolCallback) new ObservingToolCallback(
                        prefixed.callback(), prefixed.serverKey(),
                        event -> toolEvents.tryEmitNext(event), objectMapper,
                        turn.bearerToken()))
                .toList();
    }
}
