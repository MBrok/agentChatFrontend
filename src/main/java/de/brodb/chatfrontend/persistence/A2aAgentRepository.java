package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface A2aAgentRepository extends JpaRepository<A2aAgentEntity, UUID> {

    List<A2aAgentEntity> findByOwnerOrderByNameAsc(String owner);
}
