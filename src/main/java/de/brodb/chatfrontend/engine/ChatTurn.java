package de.brodb.chatfrontend.engine;

import java.util.UUID;

/**
 * Everything an engine needs to run one turn.
 *
 * @param turnId         identifies the event stream, not the message
 * @param conversationId doubles as Spring AI's {@code ChatMemory.CONVERSATION_ID}
 * @param userText       the user's prompt
 * @param credential     the caller's model key; never stored, never logged
 */
public record ChatTurn(UUID turnId, UUID conversationId, String userText, ModelCredential credential) {}
