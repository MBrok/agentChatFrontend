package de.brodb.chatfrontend.engine.direct;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Model settings that are a property of the deployment, not of the caller.
 *
 * <p>The API key is deliberately absent: it arrives per request from the user's
 * browser and is never configured, never stored and never logged.
 */
@ConfigurationProperties(prefix = "chatfrontend.model")
public record ModelProperties(String baseUrl, String name, Double temperature, Duration timeout) {

    public ModelProperties {
        if (temperature == null) {
            temperature = 0.7;
        }
        if (timeout == null) {
            // Generous: a long answer from a self-hosted model streams slowly.
            timeout = Duration.ofMinutes(5);
        }
    }
}
