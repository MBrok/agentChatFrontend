package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ToolInvocationRepository extends JpaRepository<ToolInvocationEntity, UUID> {

    List<ToolInvocationEntity> findByMessageIdInOrderByCreatedAtAsc(List<UUID> messageIds);
}
