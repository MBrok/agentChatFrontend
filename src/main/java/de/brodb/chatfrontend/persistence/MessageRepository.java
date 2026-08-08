package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageRepository extends JpaRepository<MessageEntity, UUID> {

    List<MessageEntity> findByConversationIdOrderBySeqAsc(UUID conversationId);

    void deleteByConversationId(UUID conversationId);

    /**
     * Next free sequence number. Returns 0 for an empty conversation.
     *
     * <p>Not concurrency-safe on its own — the unique constraint on
     * {@code (conversation_id, seq)} is what actually guarantees ordering, and a
     * conflicting insert surfaces as a failed turn rather than silent reordering.
     */
    @Query("select coalesce(max(m.seq) + 1, 0) from MessageEntity m where m.conversationId = :conversationId")
    int nextSeq(@Param("conversationId") UUID conversationId);
}
