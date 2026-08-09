package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The conversation-to-MCP-server link.
 *
 * <p>Plain JDBC rather than a JPA entity: it is a pure join table with no
 * identity of its own, and modelling it as a {@code @ManyToMany} would drag
 * fetch and cascade decisions into the conversation aggregate for no gain.
 */
@Repository
public class ConversationMcpServerRepository {

    private final JdbcTemplate jdbc;

    ConversationMcpServerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UUID> findServerIds(UUID conversationId) {
        return jdbc.queryForList(
                "select mcp_server_id from conversation_mcp_server where conversation_id = ?",
                UUID.class, conversationId);
    }

    public void replace(UUID conversationId, List<UUID> serverIds) {
        jdbc.update("delete from conversation_mcp_server where conversation_id = ?", conversationId);
        if (serverIds == null || serverIds.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(
                "insert into conversation_mcp_server (conversation_id, mcp_server_id) values (?, ?)",
                serverIds.stream().distinct().map(id -> new Object[] {conversationId, id}).toList());
    }
}
