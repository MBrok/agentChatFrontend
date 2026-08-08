package de.brodb.chatfrontend.mcp;

/** Lifecycle state of one MCP connection (PLAN.md §4). */
public enum McpStatus {

    /** Configured but not connected — typically because it is disabled. */
    DISCONNECTED,

    /** A connection attempt is in flight. */
    CONNECTING,

    /** Initialised, tools listed, usable. */
    READY,

    /** The last attempt failed. The app runs on regardless. */
    FAILED
}
