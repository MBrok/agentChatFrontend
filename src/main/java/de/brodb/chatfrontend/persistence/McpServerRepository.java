package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface McpServerRepository extends JpaRepository<McpServerEntity, UUID> {

    List<McpServerEntity> findByOwnerOrderByDisplayNameAsc(String owner);

    Optional<McpServerEntity> findByOwnerAndKey(String owner, String key);
}
