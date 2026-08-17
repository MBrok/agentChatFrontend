package de.brodb.chatfrontend.engine;

import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.StringNode;

/**
 * Makes tool calls visible (PLAN.md §4).
 *
 * <p>Spring AI's tool-calling advisor runs the tool loop internally, so the
 * calls never surface in the response stream. Wrapping each callback and
 * publishing into the turn's event stream is what puts them on screen — and the
 * tool cards are the main thing that makes MCP feel real to the user.
 */
public final class ObservingToolCallback implements ToolCallback {

    private static final Logger log = LoggerFactory.getLogger(ObservingToolCallback.class);

    /**
     * An MCP server returning a 200 KB file would blow the context window and
     * the bill. Cap it with a marker the model can understand.
     */
    private static final int MAX_RESULT_CHARS = 25_000;

    private final ToolCallback delegate;
    private final String serverKey;
    private final Consumer<ChatEvent> sink;
    private final ObjectMapper objectMapper;
    private final String bearerToken;

    public ObservingToolCallback(ToolCallback delegate, String serverKey,
                                 Consumer<ChatEvent> sink, ObjectMapper objectMapper,
                                 String bearerToken) {
        this.delegate = delegate;
        this.serverKey = serverKey;
        this.sink = sink;
        this.objectMapper = objectMapper;
        this.bearerToken = bearerToken;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        String id = UUID.randomUUID().toString();
        String toolName = getToolDefinition().name();

        sink.accept(new ChatEvent.ToolCall(id, serverKey, toolName, parse(toolInput)));
        long startedAt = System.nanoTime();

        // Established here, on the thread that performs the request, and gone
        // again before it is released. Null for an anonymous caller, in which
        // case the transport sends no Authorization header at all.
        try (var ignored = ToolCallCredentials.with(bearerToken)) {
            String result = toolContext == null
                    ? delegate.call(toolInput)
                    : delegate.call(toolInput, toolContext);
            String capped = truncate(result);
            sink.accept(new ChatEvent.ToolResult(id, true, parse(capped), millisSince(startedAt)));
            return capped;
        } catch (Exception e) {
            log.warn("Tool {} on {} failed", toolName, serverKey, e);
            sink.accept(new ChatEvent.ToolResult(id, false,
                    StringNode.valueOf(describe(e)), millisSince(startedAt)));
            // Rethrown on purpose: Spring AI turns this into a tool error the
            // model can see and recover from. Swallowing it would leave the
            // model waiting for a result that never comes.
            throw e;
        }
    }

    private String truncate(String result) {
        if (result == null || result.length() <= MAX_RESULT_CHARS) {
            return result;
        }
        return result.substring(0, MAX_RESULT_CHARS)
                + "\n\n[... gekuerzt: " + (result.length() - MAX_RESULT_CHARS)
                + " weitere Zeichen ...]";
    }

    /**
     * Falls back to a string node, so malformed tool output is still rendered.
     *
     * <p>Jackson 3 renamed {@code TextNode} to {@code StringNode} and made its
     * exceptions unchecked, hence the {@code RuntimeException} catch.
     */
    private JsonNode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return objectMapper.nullNode();
        }
        try {
            return objectMapper.readTree(raw);
        } catch (RuntimeException e) {
            return StringNode.valueOf(raw);
        }
    }

    private static long millisSince(long startedAtNanos) {
        return (System.nanoTime() - startedAtNanos) / 1_000_000;
    }

    private static String describe(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null || message.isBlank() ? root.getClass().getSimpleName() : message;
    }
}
