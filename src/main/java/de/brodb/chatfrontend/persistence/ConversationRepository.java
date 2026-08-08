package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationRepository extends JpaRepository<ConversationEntity, UUID> {

    List<ConversationEntity> findByOwnerAndArchivedFalseOrderByUpdatedAtDesc(String owner);
}
