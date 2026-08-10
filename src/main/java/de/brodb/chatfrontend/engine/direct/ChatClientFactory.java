package de.brodb.chatfrontend.engine.direct;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.stereotype.Component;

import com.openai.client.OpenAIClientAsyncImpl;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.credential.BearerTokenCredential;

import de.brodb.chatfrontend.engine.ModelCredential;
import de.brodb.chatfrontend.settings.AppSettingsService;

/**
 * Builds a {@link ChatClient} for a caller-supplied key.
 *
 * <p>Spring AI's OpenAI auto-configuration reads the key from a property and
 * constructs the model once at startup. Keys now arrive per request from the
 * browser, so those auto-configurations are excluded in {@code application.yml}
 * and the client is built here instead.
 *
 * <p>Clients are cached because constructing one sets up an HTTP client and a
 * connection pool — doing that per turn would be wasteful. The cache is bounded
 * and keyed by a fingerprint, never by the key itself.
 */
@Component
public class ChatClientFactory {

    private static final Logger log = LoggerFactory.getLogger(ChatClientFactory.class);

    /** Far more than a single-user deployment needs; a guard, not a tuning knob. */
    private static final int MAX_CACHED_CLIENTS = 16;

    private final ModelProperties properties;
    private final AppSettingsService appSettings;

    /** Access-ordered, so the least recently used key is the one evicted. */
    private final Map<String, ChatClient> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, ChatClient> eldest) {
                    return size() > MAX_CACHED_CLIENTS;
                }
            });

    public ChatClientFactory(ModelProperties properties, AppSettingsService appSettings) {
        this.properties = properties;
        this.appSettings = appSettings;
        // Clients are built against a base URL. When it changes, every cached
        // client is left pointing at the old endpoint.
        appSettings.onBaseUrlChanged(cache::clear);
    }

    public ChatClient forCredential(ModelCredential credential) {
        return cache.computeIfAbsent(credential.fingerprint(), fingerprint -> {
            log.debug("Building chat client for credential {}", fingerprint);
            return build(credential);
        });
    }

    /** Drops a cached client, so a rejected key is not reused after correction. */
    public void invalidate(ModelCredential credential) {
        cache.remove(credential.fingerprint());
    }

    private ChatClient build(ModelCredential credential) {
        var httpClient = SpringAiOpenAiHttpClient.builder()
                .timeout(properties.timeout())
                .build();

        var clientOptions = ClientOptions.builder()
                .httpClient(httpClient)
                .baseUrl(appSettings.current().baseUrl())
                // Not apiKey(): the SDK's own validation only recognises an
                // explicit credential and rejects the build otherwise, with
                // "At least one credential source must be specified".
                .credential(BearerTokenCredential.create(credential.value()))
                .build();

        var chatModel = OpenAiChatModel.builder()
                // Both clients must be supplied. Given only the sync one, the
                // builder constructs the async client itself from fresh
                // ClientOptions that carry no credential — and streaming, which
                // is the whole point here, runs on the async client.
                .openAiClient(new OpenAIClientImpl(clientOptions))
                .openAiClientAsync(new OpenAIClientAsyncImpl(clientOptions))
                .options(OpenAiChatOptions.builder()
                        // Placeholder only: every turn overrides these per
                        // request from the profile or the stored defaults.
                        .model(appSettings.current().model())
                        .build())
                .build();

        // No default advisors. Chat memory is attached per turn by the engine,
        // because a memory advisor demands a conversation id on every request —
        // making it a default would break any caller that has no conversation,
        // such as a connection probe.
        return ChatClient.builder(chatModel).build();
    }
}
