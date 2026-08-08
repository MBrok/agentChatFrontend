-- ChatFrontend baseline schema (PLAN.md §7).
--
-- Single user, no authentication. Every user-owned table carries `owner` from day
-- one so that introducing auth later is additive rather than a migration.
--
-- gen_random_uuid() is core Postgres since 13; no pgcrypto extension required.

-- ---------------------------------------------------------------- settings ---

create table mcp_server (
    id                uuid primary key default gen_random_uuid(),
    owner             text        not null default 'local',
    key               text        not null,
    display_name      text        not null,
    transport         text        not null default 'STREAMABLE_HTTP',
    url               text        not null,
    headers_encrypted text,
    enabled           boolean     not null default true,
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now(),
    constraint mcp_server_owner_key_uk unique (owner, key),
    constraint mcp_server_transport_ck check (transport in ('STREAMABLE_HTTP', 'SSE'))
);

create table model_profile (
    id            uuid primary key default gen_random_uuid(),
    owner         text        not null default 'local',
    name          text        not null,
    provider      text        not null default 'anthropic',
    model_id      text        not null,
    system_prompt text,
    temperature   real,
    max_tokens    integer,
    effort        text,
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now(),
    constraint model_profile_owner_name_uk unique (owner, name)
);

-- PLAN.md models this as `model_profile.mcp_server_ids uuid[]`. A join table is
-- used instead: an array cannot carry a foreign key, so deleting an MCP server
-- would leave dangling ids in every profile that referenced it.
create table model_profile_mcp_server (
    model_profile_id uuid not null references model_profile (id) on delete cascade,
    mcp_server_id    uuid not null references mcp_server (id) on delete cascade,
    primary key (model_profile_id, mcp_server_id)
);

create table a2a_agent (
    id                   uuid primary key default gen_random_uuid(),
    owner                text        not null default 'local',
    name                 text        not null,
    base_url             text        not null,
    auth_type            text        not null default 'NONE',
    credential_encrypted text,
    cached_card          jsonb,
    card_fetched_at      timestamptz,
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now(),
    constraint a2a_agent_owner_name_uk unique (owner, name),
    constraint a2a_agent_auth_type_ck check (auth_type in ('NONE', 'BEARER', 'API_KEY'))
);

-- ------------------------------------------------------------------- chat ---

create table conversation (
    id               uuid primary key default gen_random_uuid(),
    owner            text        not null default 'local',
    title            text,
    mode             text        not null default 'DIRECT',
    model_profile_id uuid references model_profile (id) on delete set null,
    a2a_agent_id     uuid references a2a_agent (id) on delete set null,
    a2a_task_id      text,
    a2a_context_id   text,
    archived         boolean     not null default false,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now(),
    constraint conversation_mode_ck check (mode in ('DIRECT', 'A2A'))
);

create index conversation_owner_updated_idx
    on conversation (owner, archived, updated_at desc);

create table message (
    id              uuid primary key default gen_random_uuid(),
    conversation_id uuid        not null references conversation (id) on delete cascade,
    seq             integer     not null,
    role            text        not null,
    content         jsonb       not null,
    finish_reason   text,
    created_at      timestamptz not null default now(),
    constraint message_conversation_seq_uk unique (conversation_id, seq),
    constraint message_role_ck check (role in ('USER', 'ASSISTANT', 'SYSTEM', 'TOOL'))
);

create table tool_invocation (
    id          uuid primary key default gen_random_uuid(),
    message_id  uuid        not null references message (id) on delete cascade,
    server_key  text        not null,
    tool_name   text        not null,
    args        jsonb,
    result      jsonb,
    ok          boolean,
    duration_ms integer,
    created_at  timestamptz not null default now()
);

create index tool_invocation_message_idx on tool_invocation (message_id);

create table artifact (
    id              uuid primary key default gen_random_uuid(),
    conversation_id uuid        not null references conversation (id) on delete cascade,
    name            text        not null,
    media_type      text,
    bytes           bytea       not null,
    created_at      timestamptz not null default now()
);

create index artifact_conversation_idx on artifact (conversation_id);
