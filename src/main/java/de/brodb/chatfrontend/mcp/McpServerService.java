package de.brodb.chatfrontend.mcp;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.brodb.chatfrontend.common.SecretCipher;
import de.brodb.chatfrontend.persistence.McpServerEntity;
import de.brodb.chatfrontend.persistence.McpServerRepository;
import de.brodb.chatfrontend.persistence.McpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Persists MCP server definitions and keeps the registry in step with them. */
@Service
public class McpServerService {

    private static final Logger log = LoggerFactory.getLogger(McpServerService.class);
    private static final String OWNER = "local";

    private final McpServerRepository repository;
    private final McpConnectionRegistry registry;
    private final SecretCipher cipher;
    private final ObjectMapper objectMapper;

    public McpServerService(McpServerRepository repository,
                            McpConnectionRegistry registry,
                            SecretCipher cipher,
                            ObjectMapper objectMapper) {
        this.repository = repository;
        this.registry = registry;
        this.cipher = cipher;
        this.objectMapper = objectMapper;
    }

    /**
     * Connects enabled servers once the application is up.
     *
     * <p>Deliberately after {@code ApplicationReadyEvent} and on a background
     * executor: a dead MCP server must never keep the app from booting.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional(readOnly = true)
    public void connectOnStartup() {
        var servers = repository.findByOwnerOrderByDisplayNameAsc(OWNER);
        if (servers.isEmpty()) {
            return;
        }
        log.info("Connecting {} configured MCP server(s) in the background", servers.size());
        registry.connectAllAsync(
                servers.stream().map(this::toConfig).toList(),
                servers.stream().filter(McpServerEntity::isEnabled).map(McpServerEntity::getId).toList());
    }

    @Transactional(readOnly = true)
    public List<McpServerEntity> list() {
        return repository.findByOwnerOrderByDisplayNameAsc(OWNER);
    }

    @Transactional(readOnly = true)
    public McpServerEntity get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Kein MCP-Server " + id));
    }

    @Transactional
    public McpServerEntity create(String key, String displayName, McpTransport transport,
                                  String url, Map<String, String> headers, boolean enabled) {
        var entity = new McpServerEntity();
        entity.setKey(key);
        entity.setDisplayName(displayName);
        entity.setTransport(transport);
        entity.setUrl(url);
        entity.setHeadersEncrypted(encodeHeaders(headers));
        entity.setEnabled(enabled);
        var saved = repository.save(entity);
        registry.upsert(toConfig(saved), saved.isEnabled());
        return saved;
    }

    /**
     * @param headers null leaves the stored headers untouched, so a client that
     *                never receives the secret cannot accidentally erase it by
     *                submitting the form again
     */
    @Transactional
    public McpServerEntity update(UUID id, String key, String displayName, McpTransport transport,
                                  String url, Map<String, String> headers, boolean enabled) {
        var entity = get(id);
        entity.setKey(key);
        entity.setDisplayName(displayName);
        entity.setTransport(transport);
        entity.setUrl(url);
        if (headers != null) {
            entity.setHeadersEncrypted(encodeHeaders(headers));
        }
        entity.setEnabled(enabled);
        var saved = repository.save(entity);
        registry.upsert(toConfig(saved), saved.isEnabled());
        return saved;
    }

    @Transactional
    public void delete(UUID id) {
        registry.remove(id);
        repository.deleteById(id);
    }

    /** Connects, lists tools and disconnects — without persisting anything. */
    public List<McpSchema.Tool> probe(String key, McpTransport transport, String url,
                                      Map<String, String> headers) {
        var config = new McpServerConfig(UUID.randomUUID(), key == null ? "probe" : key,
                "probe", transport, url, headers);
        return registry.probe(config);
    }

    /** Probes a stored server, reusing its saved headers. */
    public List<McpSchema.Tool> probeStored(UUID id) {
        return registry.probe(toConfig(get(id)));
    }

    public McpConnection reconnect(UUID id) {
        var entity = get(id);
        registry.upsert(toConfig(entity), true);
        return registry.reconnectNow(id);
    }

    public McpServerConfig toConfig(McpServerEntity entity) {
        return new McpServerConfig(entity.getId(), entity.getKey(), entity.getDisplayName(),
                entity.getTransport(), entity.getUrl(), decodeHeaders(entity.getHeadersEncrypted()));
    }

    // --------------------------------------------------------------- secrets

    private String encodeHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        return cipher.encrypt(objectMapper.writeValueAsString(headers));
    }

    private Map<String, String> decodeHeaders(String encrypted) {
        String json = cipher.decrypt(encrypted);
        if (json == null) {
            return Map.of();
        }
        return objectMapper.readValue(json, new TypeReference<Map<String, String>>() {});
    }
}
