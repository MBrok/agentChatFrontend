package de.brodb.chatfrontend.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * A reusable set of model settings, including the system prompt (PLAN.md §7).
 *
 * <p>Note that {@code model_profile_mcp_server} from V1 stays unused: which MCP
 * servers a turn may draw on is chosen per conversation (phase 3), and two
 * competing sources for the same decision would be worse than one.
 */
@Entity
@Table(name = "model_profile")
public class ModelProfileEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String owner = "local";

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String provider = "openai";

    @Column(name = "model_id", nullable = false)
    private String modelId;

    @Column(name = "system_prompt", columnDefinition = "text")
    private String systemPrompt;

    /** {@code real} in Postgres, hence Float rather than Double. */
    private Float temperature;

    @Column(name = "max_tokens")
    private Integer maxTokens;

    /** Reserved; no model behind LiteLLM reads it yet. */
    private String effort;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onInsert() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getProvider() {
        return provider;
    }

    public String getModelId() {
        return modelId;
    }

    public void setModelId(String modelId) {
        this.modelId = modelId;
    }

    public String getSystemPrompt() {
        return systemPrompt;
    }

    public void setSystemPrompt(String systemPrompt) {
        this.systemPrompt = systemPrompt;
    }

    public Float getTemperature() {
        return temperature;
    }

    public void setTemperature(Float temperature) {
        this.temperature = temperature;
    }

    public Integer getMaxTokens() {
        return maxTokens;
    }

    public void setMaxTokens(Integer maxTokens) {
        this.maxTokens = maxTokens;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
