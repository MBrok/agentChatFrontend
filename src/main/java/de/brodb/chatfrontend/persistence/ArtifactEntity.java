package de.brodb.chatfrontend.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * A file or payload produced by a remote agent (PLAN.md §6).
 *
 * <p>Stored in the database rather than on disk: they are small, they belong to
 * a conversation that is already there, and a filesystem would need its own
 * lifecycle to avoid orphans.
 */
@Entity
@Table(name = "artifact")
public class ArtifactEntity {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(nullable = false)
    private String name;

    @Column(name = "media_type")
    private String mediaType;

    // No @Lob: that asks Hibernate for a large-object type, which does not match
    // the bytea column. A plain byte[] maps to it directly.
    @Column(nullable = false)
    private byte[] bytes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ArtifactEntity() {
        // for JPA
    }

    public ArtifactEntity(UUID conversationId, String name, String mediaType, byte[] bytes) {
        this.id = UUID.randomUUID();
        this.conversationId = conversationId;
        this.name = name;
        this.mediaType = mediaType;
        this.bytes = bytes;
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

    public String getName() {
        return name;
    }

    public String getMediaType() {
        return mediaType;
    }

    public byte[] getBytes() {
        return bytes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
