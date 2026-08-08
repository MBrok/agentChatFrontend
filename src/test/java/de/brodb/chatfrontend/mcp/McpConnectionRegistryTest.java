package de.brodb.chatfrontend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import de.brodb.chatfrontend.persistence.McpServerRepository;
import de.brodb.chatfrontend.persistence.McpTransport;

/**
 * Covers the lifecycle guarantees from PLAN.md §4 that do not need a live MCP
 * server — chiefly that an unreachable one is contained rather than fatal.
 *
 * <p>A test against a real server would have to spawn one over npx, which makes
 * the build depend on the network and on Node; those paths are exercised
 * manually instead.
 */
@SpringBootTest
@ActiveProfiles("test")
class McpConnectionRegistryTest {

    /** Refuses connections immediately, so the test does not wait on a timeout. */
    private static final String DEAD_URL = "http://localhost:1/mcp";

    @Autowired
    McpConnectionRegistry registry;

    @Autowired
    McpServerService service;

    @Autowired
    McpServerRepository repository;

    private UUID created;

    @AfterEach
    void cleanUp() {
        if (created != null) {
            service.delete(created);
            created = null;
        }
    }

    @Test
    void anUnreachableServerFailsWithoutThrowing() {
        created = service.create("dead_" + suffix(), "Unreachable", McpTransport.STREAMABLE_HTTP,
                DEAD_URL, Map.of(), true).getId();

        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .until(() -> registry.require(created).status() == McpStatus.FAILED);

        var connection = registry.require(created);
        assertThat(connection.lastError()).isNotBlank();
        assertThat(connection.tools()).isEmpty();
        // The whole point: one dead server does not take the registry with it.
        assertThat(registry.all()).isNotEmpty();
    }

    @Test
    void probingAnUnreachableServerReportsTheError() {
        assertThatThrownBy(() -> service.probe("probe", McpTransport.STREAMABLE_HTTP, DEAD_URL, Map.of()))
                .isInstanceOf(McpConnectionRegistry.McpProbeException.class);
    }

    @Test
    void aDisabledServerIsNotConnected() {
        created = service.create("off_" + suffix(), "Disabled", McpTransport.STREAMABLE_HTTP,
                DEAD_URL, Map.of(), false).getId();

        assertThat(registry.require(created).status()).isEqualTo(McpStatus.DISCONNECTED);
    }

    @Test
    void headersAreEncryptedAtRestAndReadableAgain() {
        created = service.create("secret_" + suffix(), "With header", McpTransport.STREAMABLE_HTTP,
                DEAD_URL, Map.of("Authorization", "Bearer top-secret"), false).getId();

        String stored = repository.findById(created).orElseThrow().getHeadersEncrypted();
        assertThat(stored).isNotBlank();
        assertThat(stored).doesNotContain("top-secret", "Bearer", "Authorization");

        assertThat(service.toConfig(repository.findById(created).orElseThrow()).headers())
                .containsEntry("Authorization", "Bearer top-secret");
    }

    @Test
    void updatingWithoutHeadersKeepsTheStoredOnes() {
        created = service.create("keep_" + suffix(), "Keeps headers", McpTransport.STREAMABLE_HTTP,
                DEAD_URL, Map.of("Authorization", "Bearer keep-me"), false).getId();

        // null headers means "unchanged" — a client that never sees the secret
        // must not be able to erase it by submitting the form again.
        service.update(created, "keep_updated", "Renamed", McpTransport.STREAMABLE_HTTP,
                DEAD_URL, null, false);

        assertThat(service.toConfig(repository.findById(created).orElseThrow()).headers())
                .containsEntry("Authorization", "Bearer keep-me");
    }

    @Test
    void deletingRemovesTheConnectionFromTheRegistry() {
        var id = service.create("gone_" + suffix(), "Goes away", McpTransport.STREAMABLE_HTTP,
                DEAD_URL, Map.of(), false).getId();
        assertThat(registry.find(id)).isPresent();

        service.delete(id);

        assertThat(registry.find(id)).isEmpty();
    }

    /** Keeps the unique (owner, key) constraint happy across repeated runs. */
    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8).replace("-", "");
    }
}
