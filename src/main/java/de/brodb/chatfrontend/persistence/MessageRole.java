package de.brodb.chatfrontend.persistence;

/** Matches the {@code message.role} check constraint. */
public enum MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
    TOOL
}
