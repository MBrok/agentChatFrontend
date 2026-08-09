package de.brodb.chatfrontend.engine;

import java.util.List;
import java.util.UUID;

/**
 * Everything an engine needs to run one turn.
 *
 * @param turnId         identifies the event stream, not the message
 * @param conversationId doubles as Spring AI's {@code ChatMemory.CONVERSATION_ID}
 * @param userText       the user's prompt
 * @param credential     the caller's model key; never stored, never logged
 * @param mcpServerIds   MCP servers this turn may draw tools from; empty means none
 * @param modelProfileId the conversation's model profile, or null for the defaults
 */
public record ChatTurn(UUID turnId, UUID conversationId, String userText,
                       ModelCredential credential, List<UUID> mcpServerIds,
                       UUID modelProfileId) {

    public ChatTurn {
        mcpServerIds = mcpServerIds == null ? List.of() : List.copyOf(mcpServerIds);
    }
}
