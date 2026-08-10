package de.brodb.chatfrontend.engine.direct;

import de.brodb.chatfrontend.settings.AppSettingsService;

/**
 * What a turn actually sends to the model, after a profile has been resolved.
 *
 * <p>A conversation need not have a profile — the very first one a user starts
 * will not — so every field falls back to the deployment default rather than
 * failing the turn.
 *
 * @param systemPrompt null or blank means no system message is sent at all
 */
public record ModelSettings(String modelId, String systemPrompt, Double temperature,
                            Integer maxTokens) {

    public static ModelSettings defaults(AppSettingsService.ModelBaseConfig base) {
        return new ModelSettings(base.model(), null, base.temperature(), null);
    }

    public boolean hasSystemPrompt() {
        return systemPrompt != null && !systemPrompt.isBlank();
    }
}
