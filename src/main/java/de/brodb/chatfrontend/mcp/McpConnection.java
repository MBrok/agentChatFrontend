package de.brodb.chatfrontend.mcp;

import java.net.http.HttpRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.brodb.chatfrontend.engine.ToolCallCredentials;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * One MCP server connection with its own lifecycle (PLAN.md §4).
 *
 * <p>All mutations take {@link #lock} and are idempotent: they close any
 * existing client before building a new one, so a client is never leaked. State
 * is volatile because the status board reads it without locking.
 */
public final class McpConnection implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(McpConnection.class);

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration INITIALIZATION_TIMEOUT = Duration.ofSeconds(20);

    private final ReentrantLock lock = new ReentrantLock();

    private volatile McpServerConfig config;
    private volatile McpSyncClient client;
    private volatile McpStatus status = McpStatus.DISCONNECTED;
    private volatile String lastError;
    private volatile List<McpSchema.Tool> tools = List.of();
    private volatile Instant lastCheckedAt;
    /** Consecutive failures, driving the reconnect backoff. */
    private volatile int failureCount;

    McpConnection(McpServerConfig config) {
        this.config = config;
    }

    // ------------------------------------------------------------------ state

    public McpServerConfig config() {
        return config;
    }

    public McpStatus status() {
        return status;
    }

    public String lastError() {
        return lastError;
    }

    public List<McpSchema.Tool> tools() {
        return tools;
    }

    public Instant lastCheckedAt() {
        return lastCheckedAt;
    }

    /**
     * The live client, or null when not READY.
     *
     * <p>Package-private on purpose: {@code McpSyncClient} must not leak outside
     * this package (PLAN.md §12, risk 1). {@link McpToolCallbackSupplier} is the
     * one bridge to the engine.
     */
    McpSyncClient client() {
        return status == McpStatus.READY ? client : null;
    }

    int failureCount() {
        return failureCount;
    }

    // ------------------------------------------------------------- lifecycle

    /**
     * Closes any existing client and connects afresh. Safe to call repeatedly;
     * failure is recorded on the connection rather than thrown, because one dead
     * server must never take the application down with it.
     */
    void connect() {
        lock.lock();
        try {
            closeQuietly();
            status = McpStatus.CONNECTING;
            lastError = null;

            var built = McpClient.sync(transportFor(config))
                    .requestTimeout(REQUEST_TIMEOUT)
                    .initializationTimeout(INITIALIZATION_TIMEOUT)
                    .clientInfo(new McpSchema.Implementation("chatfrontend", "0.1.0"))
                    // Without this, a server that gains a tool mid-session stays
                    // invisible until restart.
                    .toolsChangeConsumer(updated -> {
                        log.info("MCP server {} reported a tool change: {} tool(s)",
                                config.key(), updated.size());
                        this.tools = List.copyOf(updated);
                    })
                    .build();

            built.initialize();
            this.client = built;
            this.tools = List.copyOf(built.listTools().tools());
            this.status = McpStatus.READY;
            this.failureCount = 0;
            log.info("MCP server {} ready with {} tool(s)", config.key(), tools.size());
        } catch (Exception e) {
            this.status = McpStatus.FAILED;
            this.lastError = describe(e);
            this.failureCount++;
            this.tools = List.of();
            closeQuietly();
            log.warn("MCP server {} failed to connect: {}", config.key(), lastError);
        } finally {
            lastCheckedAt = Instant.now();
            lock.unlock();
        }
    }

    /** Marks the connection as intentionally not connected. */
    void disconnect() {
        lock.lock();
        try {
            closeQuietly();
            status = McpStatus.DISCONNECTED;
            lastError = null;
            tools = List.of();
            lastCheckedAt = Instant.now();
        } finally {
            lock.unlock();
        }
    }

    void reconfigure(McpServerConfig updated) {
        lock.lock();
        try {
            this.config = updated;
        } finally {
            lock.unlock();
        }
    }

    /** Pings a READY connection, demoting it on error. */
    void healthCheck() {
        if (status != McpStatus.READY) {
            return;
        }
        lock.lock();
        try {
            var current = client;
            if (current == null) {
                status = McpStatus.FAILED;
                lastError = "Client verschwunden";
                return;
            }
            current.ping();
            failureCount = 0;
        } catch (Exception e) {
            status = McpStatus.FAILED;
            lastError = describe(e);
            failureCount++;
            tools = List.of();
            closeQuietly();
            log.warn("MCP server {} failed its health check: {}", config.key(), lastError);
        } finally {
            lastCheckedAt = Instant.now();
            lock.unlock();
        }
    }

    /** Refreshes the cached tool list from the live connection. */
    List<McpSchema.Tool> refreshTools() {
        lock.lock();
        try {
            var current = client;
            if (current == null || status != McpStatus.READY) {
                throw new IllegalStateException("Verbindung ist nicht bereit: " + status);
            }
            tools = List.copyOf(current.listTools().tools());
            return tools;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void close() {
        lock.lock();
        try {
            closeQuietly();
            status = McpStatus.DISCONNECTED;
        } finally {
            lock.unlock();
        }
    }

    private void closeQuietly() {
        var current = client;
        client = null;
        if (current == null) {
            return;
        }
        try {
            // Graceful first; one hung server must not stall shutdown.
            if (!current.closeGracefully()) {
                current.close();
            }
        } catch (Exception e) {
            log.debug("Ignoring error closing MCP client {}: {}", config.key(), e.toString());
        }
    }

    // --------------------------------------------------------------- helpers

    /**
     * PLAN.md sketches {@code customizeRequest(...)} for headers; that method does
     * not exist. Headers go on a prepared {@link HttpRequest.Builder} instead.
     */
    static McpClientTransport transportFor(McpServerConfig config) {
        var requestBuilder = HttpRequest.newBuilder();
        config.headers().forEach(requestBuilder::header);

        // Runs per request, so one cached connection serves every session: the
        // token is read from the calling thread rather than baked in when the
        // connection was opened.
        McpSyncHttpClientRequestCustomizer authorization =
                (builder, method, uri, body, context) -> ToolCallCredentials.bearerToken()
                        .ifPresent(token -> builder.header("Authorization", "Bearer " + token));

        return switch (config.transport()) {
            case STREAMABLE_HTTP -> HttpClientStreamableHttpTransport.builder(config.url())
                    .requestBuilder(requestBuilder)
                    .httpRequestCustomizer(authorization)
                    .build();
            case SSE -> HttpClientSseClientTransport.builder(config.url())
                    .requestBuilder(requestBuilder)
                    .httpRequestCustomizer(authorization)
                    .build();
        };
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
}
