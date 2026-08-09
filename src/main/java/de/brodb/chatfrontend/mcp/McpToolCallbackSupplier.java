package de.brodb.chatfrontend.mcp;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.SyncMcpToolCallback;
import org.springframework.stereotype.Component;

import de.brodb.chatfrontend.engine.ToolCallbackSupplier;

/**
 * Turns READY MCP connections into tool callbacks.
 *
 * <p>The only bridge between the MCP package and the engine, keeping
 * {@code McpSyncClient} out of the rest of the app (PLAN.md §12, risk 1).
 */
@Component
public class McpToolCallbackSupplier implements ToolCallbackSupplier {

    private static final Logger log = LoggerFactory.getLogger(McpToolCallbackSupplier.class);

    /**
     * Separator between server key and tool name. Two servers both exposing
     * {@code search} would otherwise collide, and the model would call whichever
     * won the race.
     */
    private static final String SEPARATOR = "__";

    private final McpConnectionRegistry registry;

    public McpToolCallbackSupplier(McpConnectionRegistry registry) {
        this.registry = registry;
    }

    @Override
    public List<PrefixedToolCallback> toolCallbacksFor(List<UUID> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return List.of();
        }

        List<PrefixedToolCallback> callbacks = new ArrayList<>();
        for (UUID serverId : serverIds) {
            var connection = registry.find(serverId).orElse(null);
            if (connection == null) {
                continue;
            }
            if (connection.status() != McpStatus.READY) {
                // Skipped rather than failing the turn: one unavailable server
                // should cost its tools, not the whole conversation.
                log.debug("Skipping MCP server {} for this turn: {}",
                        connection.config().key(), connection.status());
                continue;
            }

            var client = connection.client();
            if (client == null) {
                continue;
            }

            String serverKey = connection.config().key();
            for (var tool : connection.tools()) {
                String prefixed = serverKey + SEPARATOR + tool.name();
                var callback = SyncMcpToolCallback.builder()
                        .mcpClient(client)
                        .tool(tool)
                        .prefixedToolName(prefixed)
                        .build();
                callbacks.add(new PrefixedToolCallback(callback, serverKey, tool.name()));
            }
        }
        return callbacks;
    }
}
