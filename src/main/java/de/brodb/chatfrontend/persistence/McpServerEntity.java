package de.brodb.chatfrontend.persistence;

import java.time.Instant;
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

@Entity
@Table(name = "mcp_server")
public class McpServerEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String owner = "local";

    /** Short stable handle, used to prefix tool names (PLAN.md §4). */
    @Column(name = "key", nullable = false)
    private String key;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    // Bound as VARCHAR explicitly. Hibernate 7 otherwise uses the JDBC ENUM
    // type, which does not match this text column: H2 2.4 then cannot evaluate
    // the column's CHECK constraint at all and rejects the insert with 23514
    // CHECK_CONSTRAINT_INVALID — not a violated value, an unevaluatable
    // expression.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private McpTransport transport = McpTransport.STREAMABLE_HTTP;

    @Column(nullable = false)
    private String url;

    /** JSON object of header name to value, encrypted. Never returned to clients. */
    @Column(name = "headers_encrypted")
    private String headersEncrypted;

    @Column(nullable = false)
    private boolean enabled = true;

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

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public McpTransport getTransport() {
        return transport;
    }

    public void setTransport(McpTransport transport) {
        this.transport = transport;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getHeadersEncrypted() {
        return headersEncrypted;
    }

    public void setHeadersEncrypted(String headersEncrypted) {
        this.headersEncrypted = headersEncrypted;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
