package de.brodb.chatfrontend.agents;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.brodb.chatfrontend.common.SecretCipher;
import de.brodb.chatfrontend.persistence.A2aAgentEntity;
import de.brodb.chatfrontend.persistence.A2aAgentRepository;
import de.brodb.chatfrontend.persistence.A2aAuthType;
import org.a2aproject.sdk.A2A;
import org.a2aproject.sdk.spec.AgentCard;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Stores remote A2A agents and caches their cards (PLAN.md §6).
 *
 * <p>Cards are cached because they change rarely and a fetch per turn would be
 * a needless round trip; refreshing is an explicit action in settings.
 */
@Service
public class A2aAgentService {

    private static final Logger log = LoggerFactory.getLogger(A2aAgentService.class);
    private static final String OWNER = "local";

    private final A2aAgentRepository repository;
    private final SecretCipher cipher;
    private final ObjectMapper objectMapper;

    public A2aAgentService(A2aAgentRepository repository, SecretCipher cipher,
                           ObjectMapper objectMapper) {
        this.repository = repository;
        this.cipher = cipher;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<A2aAgentEntity> list() {
        return repository.findByOwnerOrderByNameAsc(OWNER);
    }

    @Transactional(readOnly = true)
    public A2aAgentEntity get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Kein A2A-Agent " + id));
    }

    @Transactional
    public A2aAgentEntity create(String name, String baseUrl, A2aAuthType authType,
                                 String credential) {
        var entity = new A2aAgentEntity();
        entity.setName(name);
        entity.setBaseUrl(normalise(baseUrl));
        entity.setAuthType(authType == null ? A2aAuthType.NONE : authType);
        entity.setCredentialEncrypted(cipher.encrypt(credential));
        var saved = repository.save(entity);
        // Best effort: an agent that is unreachable right now is still worth
        // storing, exactly as an unreachable MCP server is.
        tryRefreshCard(saved);
        return saved;
    }

    /** @param credential null leaves the stored one untouched */
    @Transactional
    public A2aAgentEntity update(UUID id, String name, String baseUrl, A2aAuthType authType,
                                 String credential) {
        var entity = get(id);
        entity.setName(name);
        entity.setBaseUrl(normalise(baseUrl));
        entity.setAuthType(authType == null ? A2aAuthType.NONE : authType);
        if (credential != null) {
            entity.setCredentialEncrypted(cipher.encrypt(credential));
        }
        var saved = repository.save(entity);
        tryRefreshCard(saved);
        return saved;
    }

    @Transactional
    public void delete(UUID id) {
        repository.deleteById(id);
    }

    /**
     * Fetches {@code /.well-known/agent-card.json} and caches it.
     *
     * @throws A2aCardException when the agent cannot be reached or its card is
     *                          unreadable
     */
    @Transactional
    public A2aAgentEntity refreshCard(UUID id) {
        var entity = get(id);
        var card = fetchCard(entity.getBaseUrl());
        entity.setCachedCard(objectMapper.convertValue(card, new TypeReference<Map<String, Object>>() {}));
        entity.setCardFetchedAt(Instant.now());
        return repository.save(entity);
    }

    /** The live card fetch, without touching the database. */
    public AgentCard fetchCard(String baseUrl) {
        try {
            return A2A.getAgentCard(normalise(baseUrl));
        } catch (Exception e) {
            throw new A2aCardException(describe(e), e);
        }
    }

    /** The cached card, refetched if nothing is cached yet. */
    public AgentCard cardFor(A2aAgentEntity entity) {
        if (entity.getCachedCard() != null) {
            try {
                return objectMapper.convertValue(entity.getCachedCard(), AgentCard.class);
            } catch (RuntimeException e) {
                // A card cached by an older SDK version may no longer parse.
                // Refetching is better than failing the turn.
                log.warn("Cached card for {} is unreadable, refetching", entity.getName(), e);
            }
        }
        return fetchCard(entity.getBaseUrl());
    }

    public String credentialFor(A2aAgentEntity entity) {
        return cipher.decrypt(entity.getCredentialEncrypted());
    }

    private void tryRefreshCard(A2aAgentEntity entity) {
        try {
            var card = fetchCard(entity.getBaseUrl());
            entity.setCachedCard(objectMapper.convertValue(card,
                    new TypeReference<Map<String, Object>>() {}));
            entity.setCardFetchedAt(Instant.now());
            repository.save(entity);
        } catch (RuntimeException e) {
            log.info("Could not fetch the agent card for {} yet: {}",
                    entity.getName(), e.getMessage());
        }
    }

    /** Trailing slashes produce a double slash in the well-known path. */
    private static String normalise(String baseUrl) {
        if (baseUrl == null) {
            return null;
        }
        String trimmed = baseUrl.strip();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private static String describe(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null || message.isBlank()
                ? root.getClass().getSimpleName()
                : root.getClass().getSimpleName() + ": " + message;
    }

    /** Thrown when an agent card cannot be fetched or parsed. */
    public static class A2aCardException extends RuntimeException {
        public A2aCardException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
