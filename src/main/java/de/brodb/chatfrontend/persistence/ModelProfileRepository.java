package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ModelProfileRepository extends JpaRepository<ModelProfileEntity, UUID> {

    List<ModelProfileEntity> findByOwnerOrderByNameAsc(String owner);
}
