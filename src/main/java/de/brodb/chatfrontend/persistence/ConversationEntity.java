package de.brodb.chatfrontend.persistence;

import java.time.Instant;
import java.util.UUID;

import de.brodb.chatfrontend.engine.ChatMode;
import de.brodb.chatfrontend.session.UserType;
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
@Table(name = "conversation")
public class ConversationEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String owner = "local";

    private String title;

    // Bound as VARCHAR explicitly. Hibernate 7 otherwise uses the JDBC ENUM
    // type, which does not match this text column: H2 2.4 then cannot evaluate
    // the column's CHECK constraint at all and rejects the insert with 23514
    // CHECK_CONSTRAINT_INVALID — not a violated value, an unevaluatable
    // expression.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChatMode mode = ChatMode.DIRECT;

    @Column(name = "model_profile_id")
    private UUID modelProfileId;

    @Column(name = "a2a_agent_id")
    private UUID a2aAgentId;

    @Column(name = "a2a_task_id")
    private String a2aTaskId;

    @Column(name = "a2a_context_id")
    private String a2aContextId;

    /**
     * Pinned on the first turn, never changed: the answers already given were
     * produced under this identity. Null means the conversation started
     * anonymously, which is a state rather than a missing value.
     */
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(name = "user_type")
    private UserType userType;

    @Column(nullable = false)
    private boolean archived;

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

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public ChatMode getMode() {
        return mode;
    }

    public void setMode(ChatMode mode) {
        this.mode = mode;
    }

    public UUID getModelProfileId() {
        return modelProfileId;
    }

    public void setModelProfileId(UUID modelProfileId) {
        this.modelProfileId = modelProfileId;
    }

    public UUID getA2aAgentId() {
        return a2aAgentId;
    }

    public void setA2aAgentId(UUID a2aAgentId) {
        this.a2aAgentId = a2aAgentId;
    }

    public String getA2aTaskId() {
        return a2aTaskId;
    }

    public void setA2aTaskId(String a2aTaskId) {
        this.a2aTaskId = a2aTaskId;
    }

    public String getA2aContextId() {
        return a2aContextId;
    }

    public void setA2aContextId(String a2aContextId) {
        this.a2aContextId = a2aContextId;
    }

    public UserType getUserType() {
        return userType;
    }

    public void setUserType(UserType userType) {
        this.userType = userType;
    }

    public boolean isArchived() {
        return archived;
    }

    public void setArchived(boolean archived) {
        this.archived = archived;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** Bumped when a turn completes, so the sidebar can sort by recency. */
    public void touch() {
        this.updatedAt = Instant.now();
    }
}
