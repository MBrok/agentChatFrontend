package de.brodb.chatfrontend.engine;

/** Matches the {@code conversation.mode} check constraint. */
public enum ChatMode {

    /** This app owns the agent loop: model call plus MCP tools. */
    DIRECT,

    /** The turn is delegated to a remote A2A agent. Phase 4. */
    A2A
}
