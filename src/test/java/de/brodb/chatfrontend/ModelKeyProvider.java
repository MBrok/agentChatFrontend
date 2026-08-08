package de.brodb.chatfrontend;

import org.junit.jupiter.api.Assumptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import de.brodb.chatfrontend.engine.ModelCredential;

/**
 * Supplies the model key for tests that talk to the real LiteLLM instance.
 *
 * <p>The application has no configured key — callers pass one per request — so
 * this reads a test-only property. Where it is missing, the affected tests are
 * skipped rather than failed: a machine without a key should still get a green
 * build for everything that does not need one.
 */
@Component
public class ModelKeyProvider {

    private final String key;

    ModelKeyProvider(@Value("${chatfrontend.test.model-key:}") String key) {
        this.key = key;
    }

    public ModelCredential require() {
        Assumptions.assumeTrue(key != null && !key.isBlank(),
                "Kein Modell-Key gesetzt (LITELLM_API_KEY oder chatfrontend.test.model-key)");
        return new ModelCredential(key);
    }
}
