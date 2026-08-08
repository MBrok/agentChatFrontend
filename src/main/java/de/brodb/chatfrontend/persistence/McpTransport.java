package de.brodb.chatfrontend.persistence;

/** Matches the {@code mcp_server.transport} check constraint. */
public enum McpTransport {

    /** The current MCP HTTP transport. Default for new servers. */
    STREAMABLE_HTTP,

    /** Deprecated in favour of streamable HTTP; kept for older servers. */
    SSE
}
