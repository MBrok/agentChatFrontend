-- H2 mirror of the Postgres baseline, for running without a database server.
--
-- Same tables, same constraints, same column names -- only the types differ,
-- so entity mappings stay identical:
--   jsonb       -> json          (Hibernate's SqlTypes.JSON maps to both)
--   timestamptz -> timestamp with time zone
--   bytea       -> varbinary
--
-- Ids are generated in Java (@PrePersist), so no gen_random_uuid() equivalent
-- is needed here; that default was only ever a safety net.
--
-- Keep this in step with postgresql/ by hand. Divergence is the standing risk
-- of supporting two engines, which is why this one is a fallback rather than
-- an equal option.

create table mcp_server (
    id                uuid primary key,
    owner             varchar(255) not null default 'local',
    key               varchar(255) not null,
    display_name      varchar(255) not null,
    transport         varchar(50)  not null default 'STREAMABLE_HTTP',
    url               varchar(1000) not null,
    headers_encrypted varchar(8000),
    enabled           boolean      not null default true,
    created_at        timestamp with time zone not null default current_timestamp,
    updated_at        timestamp with time zone not null default current_timestamp,
    constraint mcp_server_owner_key_uk unique (owner, key),
    constraint mcp_server_transport_ck check (transport in ('STREAMABLE_HTTP', 'SSE'))
);

create table model_profile (
    id            uuid primary key,
    owner         varchar(255) not null default 'local',
    name          varchar(255) not null,
    provider      varchar(100) not null default 'openai',
    model_id      varchar(255) not null,
    system_prompt varchar(20000),
    temperature   real,
    max_tokens    integer,
    effort        varchar(50),
    created_at    timestamp with time zone not null default current_timestamp,
    updated_at    timestamp with time zone not null default current_timestamp,
    constraint model_profile_owner_name_uk unique (owner, name)
);

create table model_profile_mcp_server (
    model_profile_id uuid not null references model_profile (id) on delete cascade,
    mcp_server_id    uuid not null references mcp_server (id) on delete cascade,
    primary key (model_profile_id, mcp_server_id)
);

create table a2a_agent (
    id                   uuid primary key,
    owner                varchar(255) not null default 'local',
    name                 varchar(255) not null,
    base_url             varchar(1000) not null,
    auth_type            varchar(50)  not null default 'NONE',
    credential_encrypted varchar(8000),
    cached_card          json,
    card_fetched_at      timestamp with time zone,
    created_at           timestamp with time zone not null default current_timestamp,
    updated_at           timestamp with time zone not null default current_timestamp,
    constraint a2a_agent_owner_name_uk unique (owner, name),
    constraint a2a_agent_auth_type_ck check (auth_type in ('NONE', 'BEARER', 'API_KEY'))
);

create table conversation (
    id               uuid primary key,
    owner            varchar(255) not null default 'local',
    title            varchar(1000),
    mode             varchar(20)  not null default 'DIRECT',
    model_profile_id uuid references model_profile (id) on delete set null,
    a2a_agent_id     uuid references a2a_agent (id) on delete set null,
    a2a_task_id      varchar(255),
    a2a_context_id   varchar(255),
    archived         boolean      not null default false,
    created_at       timestamp with time zone not null default current_timestamp,
    updated_at       timestamp with time zone not null default current_timestamp,
    constraint conversation_mode_ck check (mode in ('DIRECT', 'A2A'))
);

create index conversation_owner_updated_idx
    on conversation (owner, archived, updated_at desc);

create table message (
    id              uuid primary key,
    conversation_id uuid        not null references conversation (id) on delete cascade,
    seq             integer     not null,
    role            varchar(20) not null,
    content         json        not null,
    finish_reason   varchar(50),
    created_at      timestamp with time zone not null default current_timestamp,
    constraint message_conversation_seq_uk unique (conversation_id, seq),
    constraint message_role_ck check (role in ('USER', 'ASSISTANT', 'SYSTEM', 'TOOL'))
);

create table tool_invocation (
    id          uuid primary key,
    message_id  uuid         not null references message (id) on delete cascade,
    server_key  varchar(255) not null,
    tool_name   varchar(255) not null,
    args        json,
    result      json,
    ok          boolean,
    duration_ms integer,
    created_at  timestamp with time zone not null default current_timestamp
);

create index tool_invocation_message_idx on tool_invocation (message_id);

create table artifact (
    id              uuid primary key,
    conversation_id uuid         not null references conversation (id) on delete cascade,
    name            varchar(255) not null,
    media_type      varchar(255),
    bytes           varbinary(1048576) not null,
    created_at      timestamp with time zone not null default current_timestamp
);

create index artifact_conversation_idx on artifact (conversation_id);
