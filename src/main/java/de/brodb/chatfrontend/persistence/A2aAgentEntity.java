package de.brodb.chatfrontend.persistence;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * A remote A2A agent (PLAN.md §6).
 *
 * <p>The agent card is cached rather than fetched per turn: cards change, but
 * not that often, and a fetch on every message would be a needless round trip.
 * Refreshing is a manual action in settings.
 */
@Entity
@Table(name = "a2a_agent")
public class A2aAgentEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String owner = "local";

    @Column(nullable = false)
    private String name;

    @Column(name = "base_url", nullable = false)
    private String baseUrl;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(name = "auth_type", nullable = false)
    private A2aAuthType authType = A2aAuthType.NONE;

    /** Bearer token or API key, encrypted. Never returned to clients. */
    @Column(name = "credential_encrypted")
    private String credentialEncrypted;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "cached_card", columnDefinition = "jsonb")
    private Map<String, Object> cachedCard;

    @Column(name = "card_fetched_at")
    private Instant cardFetchedAt;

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

    public String getOwner() {
        return owner;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public A2aAuthType getAuthType() {
        return authType;
    }

    public void setAuthType(A2aAuthType authType) {
        this.authType = authType;
    }

    public String getCredentialEncrypted() {
        return credentialEncrypted;
    }

    public void setCredentialEncrypted(String credentialEncrypted) {
        this.credentialEncrypted = credentialEncrypted;
    }

    public Map<String, Object> getCachedCard() {
        return cachedCard;
    }

    public void setCachedCard(Map<String, Object> cachedCard) {
        this.cachedCard = cachedCard;
    }

    public Instant getCardFetchedAt() {
        return cardFetchedAt;
    }

    public void setCardFetchedAt(Instant cardFetchedAt) {
        this.cardFetchedAt = cardFetchedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
