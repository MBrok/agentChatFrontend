package de.brodb.chatfrontend.persistence;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * One tool call belonging to an assistant message: what the UI renders as a
 * collapsible card.
 *
 * <p>{@code args} and {@code result} are stored as JSON objects. Tool arguments
 * always are; results need not be, so a non-object result is wrapped under a
 * {@code value} key rather than changing the column type.
 */
@Entity
@Table(name = "tool_invocation")
public class ToolInvocationEntity {

    @Id
    private UUID id;

    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @Column(name = "server_key", nullable = false)
    private String serverKey;

    @Column(name = "tool_name", nullable = false)
    private String toolName;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> args;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> result;

    private Boolean ok;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ToolInvocationEntity() {
        // for JPA
    }

    public ToolInvocationEntity(UUID messageId, String serverKey, String toolName,
                                Map<String, Object> args, Map<String, Object> result,
                                Boolean ok, Integer durationMs) {
        this.id = UUID.randomUUID();
        this.messageId = messageId;
        this.serverKey = serverKey;
        this.toolName = toolName;
        this.args = args;
        this.result = result;
        this.ok = ok;
        this.durationMs = durationMs;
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

    public UUID getMessageId() {
        return messageId;
    }

    public String getServerKey() {
        return serverKey;
    }

    public String getToolName() {
        return toolName;
    }

    public Map<String, Object> getArgs() {
        return args;
    }

    public Map<String, Object> getResult() {
        return result;
    }

    public Boolean getOk() {
        return ok;
    }

    public Integer getDurationMs() {
        return durationMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
