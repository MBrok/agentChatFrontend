package de.brodb.chatfrontend.mcp;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.PreDestroy;

/**
 * Owns MCP client lifecycles, because Spring AI's auto-configuration cannot
 * (PLAN.md §2 and §4). Its clients are built during auto-configuration from
 * {@code application.yml} and live for the lifetime of the context; the settings
 * menu needs servers to come and go at runtime.
 *
 * <p>This is the only place that touches {@code McpSyncClient}. A future Spring
 * AI release that supports dynamic registration should be a swap here, not a
 * rewrite spread across the app.
 */
@Component
public class McpConnectionRegistry implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(McpConnectionRegistry.class);

    /** Cap on the reconnect backoff, in health-check cycles. */
    private static final int MAX_BACKOFF_CYCLES = 16;

    private final Map<UUID, McpConnection> connections = new ConcurrentHashMap<>();
    private final ExecutorService executor;
    /** Health-check cycles elapsed, used to space out reconnect attempts. */
    private volatile long cycle;

    public McpConnectionRegistry(ExecutorService turnExecutor) {
        this.executor = turnExecutor;
    }

    // ------------------------------------------------------------- lifecycle

    /**
     * Connects known servers after startup, off the main thread.
     *
     * <p>Startup must never block on an MCP server: a dead one shows as FAILED
     * in settings instead of preventing the application from booting.
     */
    public void connectAllAsync(List<McpServerConfig> configs, List<UUID> enabledIds) {
        for (McpServerConfig config : configs) {
            var connection = connections.computeIfAbsent(config.id(), id -> new McpConnection(config));
            connection.reconfigure(config);
            if (enabledIds.contains(config.id())) {
                executor.submit(connection::connect);
            } else {
                connection.disconnect();
            }
        }
    }

    /** Adds or replaces a connection and connects it in the background. */
    public McpConnection upsert(McpServerConfig config, boolean enabled) {
        var connection = connections.computeIfAbsent(config.id(), id -> new McpConnection(config));
        connection.reconfigure(config);
        if (enabled) {
            executor.submit(connection::connect);
        } else {
            connection.disconnect();
        }
        return connection;
    }

    /** Connects synchronously and reports the outcome. Used by reconnect. */
    public McpConnection reconnectNow(UUID id) {
        var connection = require(id);
        connection.connect();
        return connection;
    }

    public void remove(UUID id) {
        var connection = connections.remove(id);
        if (connection != null) {
            connection.close();
        }
    }

    public Optional<McpConnection> find(UUID id) {
        return Optional.ofNullable(connections.get(id));
    }

    public McpConnection require(UUID id) {
        var connection = connections.get(id);
        if (connection == null) {
            throw new java.util.NoSuchElementException("Keine MCP-Verbindung " + id);
        }
        return connection;
    }

    public List<McpConnection> all() {
        return List.copyOf(connections.values());
    }

    /**
     * Opens a throwaway connection, lists its tools and closes it again —
     * without touching the registry. This backs the "Test connection" button,
     * which is worth more than any amount of error-message polish.
     */
    public List<McpSchema.Tool> probe(McpServerConfig config) {
        var probe = new McpConnection(config);
        try {
            probe.connect();
            if (probe.status() != McpStatus.READY) {
                throw new McpProbeException(probe.lastError() == null
                        ? "Verbindung fehlgeschlagen" : probe.lastError());
            }
            return probe.tools();
        } finally {
            probe.close();
        }
    }

    // ----------------------------------------------------------- maintenance

    /**
     * Pings READY connections and retries FAILED ones with exponential backoff,
     * so a permanently dead server is not hammered once a minute forever.
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    void healthCheck() {
        cycle++;
        for (McpConnection connection : connections.values()) {
            switch (connection.status()) {
                case READY -> executor.submit(connection::healthCheck);
                case FAILED -> {
                    if (dueForRetry(connection.failureCount())) {
                        executor.submit(connection::connect);
                    }
                }
                default -> {
                    // DISCONNECTED is deliberate; CONNECTING is already in flight.
                }
            }
        }
    }

    private boolean dueForRetry(int failureCount) {
        int interval = Math.min(1 << Math.min(failureCount, 4), MAX_BACKOFF_CYCLES);
        return cycle % interval == 0;
    }

    @PreDestroy
    @Override
    public void close() {
        log.info("Closing {} MCP connection(s)", connections.size());
        for (McpConnection connection : connections.values()) {
            try {
                connection.close();
            } catch (Exception e) {
                // One hung server must not stall shutdown.
                log.debug("Ignoring error closing {}: {}", connection.config().key(), e.toString());
            }
        }
        connections.clear();
    }

    /** Thrown when a probe cannot reach the server. */
    public static class McpProbeException extends RuntimeException {
        public McpProbeException(String message) {
            super(message);
        }
    }
}
