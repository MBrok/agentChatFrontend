package de.brodb.chatfrontend.engine;

import java.util.List;
import java.util.UUID;

import org.springframework.ai.tool.ToolCallback;

/**
 * Supplies the tools a turn may use.
 *
 * <p>Exists so the engine never sees {@code McpSyncClient}: the MCP package
 * implements it, and a second source of tools later is an extra implementation
 * rather than a change here (PLAN.md §12, risk 1).
 */
public interface ToolCallbackSupplier {

    /**
     * @param serverIds which servers to draw from; empty means no tools
     * @return callbacks for every READY server in the set, names already
     *         prefixed to avoid collisions
     */
    List<PrefixedToolCallback> toolCallbacksFor(List<UUID> serverIds);

    /**
     * A callback together with the server it came from, so the UI can show the
     * badge and the un-prefixed name.
     */
    record PrefixedToolCallback(ToolCallback callback, String serverKey, String originalToolName) {}
}
