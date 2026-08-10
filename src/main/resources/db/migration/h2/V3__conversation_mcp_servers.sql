-- H2 mirror of the Postgres file.

create table conversation_mcp_server (
    conversation_id uuid not null references conversation (id) on delete cascade,
    mcp_server_id   uuid not null references mcp_server (id) on delete cascade,
    primary key (conversation_id, mcp_server_id)
);

create index conversation_mcp_server_conversation_idx
    on conversation_mcp_server (conversation_id);
