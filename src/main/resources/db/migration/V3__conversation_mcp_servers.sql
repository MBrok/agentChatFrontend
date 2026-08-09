-- Which MCP servers a conversation may use (PLAN.md §10: "MCP server chips,
-- toggleable per conversation").
--
-- A join table rather than an array column, for the same reason as
-- model_profile_mcp_server: deleting a server must not leave dangling ids
-- behind in every conversation that referenced it.

create table conversation_mcp_server (
    conversation_id uuid not null references conversation (id) on delete cascade,
    mcp_server_id   uuid not null references mcp_server (id) on delete cascade,
    primary key (conversation_id, mcp_server_id)
);

create index conversation_mcp_server_conversation_idx
    on conversation_mcp_server (conversation_id);
