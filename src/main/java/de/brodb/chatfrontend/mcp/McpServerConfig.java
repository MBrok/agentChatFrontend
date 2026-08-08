package de.brodb.chatfrontend.mcp;

import java.util.Map;
import java.util.UUID;

import de.brodb.chatfrontend.persistence.McpTransport;

/**
 * A resolved MCP server definition: what the registry needs to open a
 * connection, with headers already decrypted.
 *
 * <p>Not a record, because a record's generated {@code toString} would print the
 * headers — which carry bearer tokens.
 */
public final class McpServerConfig {

    private final UUID id;
    private final String key;
    private final String displayName;
    private final McpTransport transport;
    private final String url;
    private final Map<String, String> headers;

    public McpServerConfig(UUID id, String key, String displayName, McpTransport transport,
                           String url, Map<String, String> headers) {
        this.id = id;
        this.key = key;
        this.displayName = displayName;
        this.transport = transport;
        this.url = url;
        this.headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    public UUID id() {
        return id;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    public McpTransport transport() {
        return transport;
    }

    public String url() {
        return url;
    }

    public Map<String, String> headers() {
        return headers;
    }

    @Override
    public String toString() {
        return "McpServerConfig[" + key + " " + transport + " " + url
                + ", " + headers.size() + " header(s)]";
    }
}
