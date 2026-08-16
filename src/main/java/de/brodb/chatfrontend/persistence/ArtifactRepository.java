package de.brodb.chatfrontend.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ArtifactRepository extends JpaRepository<ArtifactEntity, UUID> {
}
