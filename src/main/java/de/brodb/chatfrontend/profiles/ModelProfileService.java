package de.brodb.chatfrontend.profiles;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.brodb.chatfrontend.settings.AppSettingsService;
import de.brodb.chatfrontend.engine.direct.ModelSettings;
import de.brodb.chatfrontend.persistence.ModelProfileEntity;
import de.brodb.chatfrontend.persistence.ModelProfileMcpServerRepository;
import de.brodb.chatfrontend.persistence.ModelProfileRepository;

/** Reusable model settings, including the system prompt (PLAN.md §7). */
@Service
public class ModelProfileService {

    private static final String OWNER = "local";

    private final ModelProfileRepository repository;
    private final ModelProfileMcpServerRepository profileServers;
    private final AppSettingsService appSettings;

    public ModelProfileService(ModelProfileRepository repository,
                               ModelProfileMcpServerRepository profileServers,
                               AppSettingsService appSettings) {
        this.repository = repository;
        this.profileServers = profileServers;
        this.appSettings = appSettings;
    }

    @Transactional(readOnly = true)
    public List<UUID> mcpServerIds(UUID profileId) {
        return profileId == null ? List.of() : profileServers.findServerIds(profileId);
    }

    @Transactional(readOnly = true)
    public List<ModelProfileEntity> list() {
        return repository.findByOwnerOrderByNameAsc(OWNER);
    }

    @Transactional(readOnly = true)
    public ModelProfileEntity get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Kein Modellprofil " + id));
    }

    @Transactional
    public ModelProfileEntity create(String name, String modelId, String systemPrompt,
                                     Float temperature, Integer maxTokens,
                                     List<UUID> mcpServerIds) {
        var entity = new ModelProfileEntity();
        apply(entity, name, modelId, systemPrompt, temperature, maxTokens);
        // saveAndFlush, not save: the join-table insert below goes through plain
        // JDBC, which does not see a row JPA has not written yet — the foreign
        // key fails on an id that exists only in the persistence context.
        var saved = repository.saveAndFlush(entity);
        profileServers.replace(saved.getId(), mcpServerIds);
        return saved;
    }

    @Transactional
    public ModelProfileEntity update(UUID id, String name, String modelId, String systemPrompt,
                                     Float temperature, Integer maxTokens,
                                     List<UUID> mcpServerIds) {
        var entity = get(id);
        apply(entity, name, modelId, systemPrompt, temperature, maxTokens);
        var saved = repository.saveAndFlush(entity);
        if (mcpServerIds != null) {
            profileServers.replace(id, mcpServerIds);
        }
        return saved;
    }

    @Transactional
    public void delete(UUID id) {
        repository.deleteById(id);
    }

    /**
     * Resolves what a turn should send.
     *
     * <p>A missing or deleted profile falls back to the deployment defaults
     * instead of failing: a conversation started before any profile existed must
     * keep working, and so must one whose profile was deleted underneath it.
     */
    @Transactional(readOnly = true)
    public ModelSettings settingsFor(UUID profileId) {
        var base = appSettings.current();
        if (profileId == null) {
            return ModelSettings.defaults(base);
        }
        return repository.findById(profileId)
                .map(profile -> new ModelSettings(
                        blankToNull(profile.getModelId(), base.model()),
                        profile.getSystemPrompt(),
                        profile.getTemperature() == null
                                ? base.temperature() : profile.getTemperature().doubleValue(),
                        profile.getMaxTokens()))
                .orElseGet(() -> ModelSettings.defaults(base));
    }

    private void apply(ModelProfileEntity entity, String name, String modelId, String systemPrompt,
                       Float temperature, Integer maxTokens) {
        entity.setName(name);
        entity.setModelId(blankToNull(modelId, appSettings.current().model()));
        entity.setSystemPrompt(systemPrompt == null || systemPrompt.isBlank() ? null : systemPrompt);
        entity.setTemperature(temperature);
        entity.setMaxTokens(maxTokens);
    }

    private static String blankToNull(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
