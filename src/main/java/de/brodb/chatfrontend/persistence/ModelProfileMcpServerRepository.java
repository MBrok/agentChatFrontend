package de.brodb.chatfrontend.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Which MCP servers an agent may use — the join table from V1, now the live
 * source.
 *
 * <p>Tools used to be chosen per conversation. They belong to the agent: the
 * system prompt and the tools it can reach are one configuration, and splitting
 * them across two screens made an agent mean different things in different
 * chats.
 */
@Repository
public class ModelProfileMcpServerRepository {

    private final JdbcTemplate jdbc;

    ModelProfileMcpServerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UUID> findServerIds(UUID modelProfileId) {
        return jdbc.queryForList(
                "select mcp_server_id from model_profile_mcp_server where model_profile_id = ?",
                UUID.class, modelProfileId);
    }

    public void replace(UUID modelProfileId, List<UUID> serverIds) {
        jdbc.update("delete from model_profile_mcp_server where model_profile_id = ?",
                modelProfileId);
        if (serverIds == null || serverIds.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(
                "insert into model_profile_mcp_server (model_profile_id, mcp_server_id) values (?, ?)",
                serverIds.stream().distinct().map(id -> new Object[] {modelProfileId, id}).toList());
    }
}
