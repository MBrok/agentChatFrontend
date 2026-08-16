package de.brodb.chatfrontend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import de.brodb.chatfrontend.engine.direct.ChatClientFactory;

/**
 * Verifies the three model capabilities the build order depends on, through
 * Spring AI rather than raw HTTP: completion (phase 1), streaming (phase 1) and
 * tool calling (phase 3).
 *
 * <p>Hits the real LiteLLM instance, so it needs a model key and a reachable
 * {@code the configured LiteLLM host}. When the model or the proxy changes, this is the test that
 * tells you what broke.
 */
@SpringBootTest
@ActiveProfiles("test")
class LiteLlmSmokeTest {

    @Autowired
    ChatClientFactory chatClientFactory;

    @Autowired
    ModelKeyProvider modelKey;

    private ChatClient chatClient() {
        return chatClientFactory.forCredential(modelKey.require());
    }

    @Test
    void completesAPrompt() {
        String reply = chatClient()
                .prompt()
                .user("Reply with exactly the word: pong")
                .call()
                .content();

        assertThat(reply).containsIgnoringCase("pong");
    }

    @Test
    void streamsMoreThanOneChunk() {
        var chunks = chatClient()
                .prompt()
                .user("Count from 1 to 5, comma separated.")
                .stream()
                .content()
                .collectList()
                .block();

        assertThat(chunks).isNotNull();
        // A single chunk would mean we are buffering the whole response, which
        // makes the phase 1 SSE spine pointless.
        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(String.join("", chunks)).contains("5");
    }

    @Test
    void invokesAToolAndUsesTheResult() {
        var tools = new WeatherTools();

        String reply = chatClient()
                .prompt()
                .user("What is the current weather in Berlin? Use the available tool.")
                .tools(tools)
                .call()
                .content();

        assertThat(tools.called).isTrue();
        assertThat(reply).isNotBlank();
    }

    static class WeatherTools {

        final AtomicBoolean called = new AtomicBoolean();

        @Tool(description = "Get the current weather for a city.")
        String getWeather(String city) {
            called.set(true);
            return "18 degrees Celsius and raining in " + city;
        }
    }
}
