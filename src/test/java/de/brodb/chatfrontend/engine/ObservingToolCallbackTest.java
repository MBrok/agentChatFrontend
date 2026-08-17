package de.brodb.chatfrontend.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import tools.jackson.databind.json.JsonMapper;

/**
 * Plain unit test — no Spring, no network. The decorator is the piece that makes
 * tool calls visible at all, so its contract is worth pinning down cheaply.
 */
class ObservingToolCallbackTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final List<ChatEvent> events = new ArrayList<>();

    @Test
    void emitsCallThenResult() {
        var callback = wrap(input -> "{\"sum\":42}");

        String result = callback.call("{\"a\":21,\"b\":21}");

        assertThat(result).isEqualTo("{\"sum\":42}");
        assertThat(events).hasSize(2);

        var call = (ChatEvent.ToolCall) events.get(0);
        assertThat(call.server()).isEqualTo("everything");
        assertThat(call.tool()).isEqualTo("everything__get_sum");
        assertThat(call.args().get("a").asInt()).isEqualTo(21);

        var toolResult = (ChatEvent.ToolResult) events.get(1);
        assertThat(toolResult.id()).isEqualTo(call.id());
        assertThat(toolResult.ok()).isTrue();
        assertThat(toolResult.result().get("sum").asInt()).isEqualTo(42);
        assertThat(toolResult.millis()).isNotNegative();
    }

    @Test
    void handlesArrayResults() {
        // MCP returns its content as an array. Jackson 3 throws on asString()
        // for containers, which previously killed the whole turn.
        var callback = wrap(input -> "[{\"type\":\"text\",\"text\":\"42\"}]");

        callback.call("{}");

        var toolResult = (ChatEvent.ToolResult) events.get(1);
        assertThat(toolResult.result().isArray()).isTrue();
        assertThat(toolResult.result().get(0).get("text").asString()).isEqualTo("42");
    }

    @Test
    void keepsNonJsonOutputAsText() {
        var callback = wrap(input -> "nicht wirklich JSON");

        callback.call("{}");

        var toolResult = (ChatEvent.ToolResult) events.get(1);
        assertThat(toolResult.result().asString()).isEqualTo("nicht wirklich JSON");
    }

    @Test
    void truncatesOversizedOutput() {
        String huge = "x".repeat(30_000);
        var callback = wrap(input -> huge);

        String result = callback.call("{}");

        // A 200 KB file would blow the context window and the bill.
        assertThat(result).hasSizeLessThan(huge.length());
        assertThat(result).contains("gekuerzt");
        assertThat(result).startsWith("x".repeat(100));
    }

    @Test
    void reportsFailureAndRethrows() {
        var callback = wrap(input -> {
            throw new IllegalStateException("Server sagt nein");
        });

        assertThatThrownBy(() -> callback.call("{}"))
                .isInstanceOf(IllegalStateException.class);

        var toolResult = (ChatEvent.ToolResult) events.get(1);
        assertThat(toolResult.ok()).isFalse();
        assertThat(toolResult.result().asString()).contains("Server sagt nein");
    }

    @Test
    void makesTheBearerTokenVisibleToTheTransportDuringTheCall() {
        var seen = new java.util.concurrent.atomic.AtomicReference<String>();
        var delegate = delegateThat(input -> {
            // Was der Transport-Customizer zum Zeitpunkt der Anfrage sieht.
            seen.set(ToolCallCredentials.bearerToken().orElse(null));
            return "{}";
        });

        new ObservingToolCallback(delegate, "everything", events::add, mapper, "tok-123")
                .call("{}");

        assertThat(seen.get()).isEqualTo("tok-123");
        // Und danach wieder fort, damit kein Aufruf den Token eines anderen sieht.
        assertThat(ToolCallCredentials.bearerToken()).isEmpty();
    }

    @Test
    void anonymousCallersLeaveNoToken() {
        var seen = new java.util.concurrent.atomic.AtomicReference<String>("gesetzt");
        var delegate = delegateThat(input -> {
            seen.set(ToolCallCredentials.bearerToken().orElse(null));
            return "{}";
        });

        new ObservingToolCallback(delegate, "everything", events::add, mapper, null).call("{}");

        assertThat(seen.get()).isNull();
    }

    private ObservingToolCallback wrap(java.util.function.Function<String, String> behaviour) {
        ToolCallback delegate = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder()
                        .name("everything__get_sum")
                        .description("Adds two numbers")
                        .inputSchema("{\"type\":\"object\"}")
                        .build();
            }

            @Override
            public String call(String toolInput) {
                return behaviour.apply(toolInput);
            }

            @Override
            public String call(String toolInput, ToolContext toolContext) {
                return call(toolInput);
            }
        };
        return new ObservingToolCallback(delegate, "everything", events::add, mapper, null);
    }

    private ToolCallback delegateThat(java.util.function.Function<String, String> behaviour) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder()
                        .name("everything__get_sum")
                        .description("Adds two numbers")
                        .inputSchema("{\"type\":\"object\"}")
                        .build();
            }

            @Override
            public String call(String toolInput) {
                return behaviour.apply(toolInput);
            }

            @Override
            public String call(String toolInput, ToolContext toolContext) {
                return call(toolInput);
            }
        };
    }
}
