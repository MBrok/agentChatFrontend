package de.brodb.chatfrontend.persistence;

import java.time.Instant;
import java.util.LinkedHashMap;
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
import jakarta.persistence.Table;

/**
 * The UI's source of truth for a message (PLAN.md §5). Deliberately separate
 * from {@code SPRING_AI_CHAT_MEMORY}, which is the model's context window.
 */
@Entity
@Table(name = "message")
public class MessageEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    /** Per-conversation ordering; unique together with the conversation. */
    @Column(nullable = false)
    private int seq;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageRole role;

    /**
     * Stored as {@code jsonb} so structured content (blocks, attachments) can be
     * added without a migration. Today it holds a single {@code text} key.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> content = new LinkedHashMap<>();

    @Column(name = "finish_reason")
    private String finishReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MessageEntity() {
        // for JPA
    }

    public MessageEntity(UUID conversationId, int seq, MessageRole role, String text) {
        this.id = UUID.randomUUID();
        this.conversationId = conversationId;
        this.seq = seq;
        this.role = role;
        setText(text);
    }

    @PrePersist
    void onInsert() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public int getSeq() {
        return seq;
    }

    public MessageRole getRole() {
        return role;
    }

    public String getText() {
        Object text = content.get("text");
        return text == null ? "" : text.toString();
    }

    public void setText(String text) {
        content.put("text", text == null ? "" : text);
    }

    public String getFinishReason() {
        return finishReason;
    }

    public void setFinishReason(String finishReason) {
        this.finishReason = finishReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
