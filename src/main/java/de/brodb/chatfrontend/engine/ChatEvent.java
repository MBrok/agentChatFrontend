package de.brodb.chatfrontend.engine;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tools.jackson.databind.JsonNode;

/**
 * The unified event protocol both engines emit (PLAN.md §3).
 *
 * <p>Direct mode never emits {@link TaskStatus}; A2A mode rarely emits
 * {@link ToolCall}. The frontend tolerates absence rather than branching on
 * mode — that is the entire point of this type, and the reason there is one
 * reducer in the UI instead of two.
 *
 * <p>Two Jackson generations are on the classpath: Boot 4.1 serialises with
 * Jackson 3 ({@code tools.jackson}), while Spring AI still pulls Jackson 2.
 * Annotations are shared between them ({@code com.fasterxml.jackson.annotation}),
 * but {@code JsonNode} is not — this uses the Jackson 3 one so Boot's own mapper
 * handles it natively.
 *
 * <p>Subtype names are declared explicitly rather than derived, because they are
 * wire format: the frontend reducer switches on {@code type}, so they must not
 * drift when a record is renamed.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = ChatEvent.MessageStart.class, name = "message_start"),
        @JsonSubTypes.Type(value = ChatEvent.TextDelta.class, name = "text_delta"),
        @JsonSubTypes.Type(value = ChatEvent.ThinkingDelta.class, name = "thinking_delta"),
        @JsonSubTypes.Type(value = ChatEvent.ToolCall.class, name = "tool_call"),
        @JsonSubTypes.Type(value = ChatEvent.ToolResult.class, name = "tool_result"),
        @JsonSubTypes.Type(value = ChatEvent.TaskStatus.class, name = "task_status"),
        @JsonSubTypes.Type(value = ChatEvent.Artifact.class, name = "artifact"),
        @JsonSubTypes.Type(value = ChatEvent.Usage.class, name = "usage"),
        @JsonSubTypes.Type(value = ChatEvent.Failure.class, name = "failure"),
        @JsonSubTypes.Type(value = ChatEvent.MessageEnd.class, name = "message_end"),
})
public sealed interface ChatEvent {

    /** A new assistant message begins. */
    record MessageStart(String messageId) implements ChatEvent {}

    /** A chunk of assistant text. */
    record TextDelta(String text) implements ChatEvent {}

    /** A chunk of assistant reasoning, when the model exposes it. */
    record ThinkingDelta(String text) implements ChatEvent {}

    /** A tool is about to run. Phase 3. */
    record ToolCall(String id, String server, String tool, JsonNode args) implements ChatEvent {}

    /** A tool finished. Phase 3. */
    record ToolResult(String id, boolean ok, JsonNode result, long millis) implements ChatEvent {}

    /** Remote A2A task progress. Phase 4. */
    record TaskStatus(String taskId, String state) implements ChatEvent {}

    /** A file or structured payload produced by an A2A agent. Phase 4. */
    record Artifact(String id, String name, String mediaType, String href) implements ChatEvent {}

    /** Token accounting for the turn. */
    record Usage(int inputTokens, int outputTokens) implements ChatEvent {}

    /**
     * The turn failed. Terminal: no {@link MessageEnd} follows.
     *
     * @param code a stable, machine-readable taxonomy key
     */
    record Failure(String code, String message) implements ChatEvent {}

    /** The assistant message is complete. Terminal. */
    record MessageEnd(String messageId, String finishReason) implements ChatEvent {}
}
