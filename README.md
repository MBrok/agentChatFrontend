# ChatFrontend

AI chat app with chat history, runtime-configurable MCP servers, and two operating
modes (direct agent loop / A2A delegation). See [PLAN.md](PLAN.md) for the design and
the phased build order.

**Status: both paths work end to end.**

*Direct* — an agent carries a system prompt, model settings and its MCP tools; a
conversation picks one at the start and it is then fixed. Tool calls stream as events
and render as cards.

*A2A* — a conversation can delegate to a remote agent instead. Its task status,
artifacts and text map onto the same event protocol, artifacts are stored and
downloadable. Verified against a real counterpart (see below), not only against
failure paths.

Configuration lives in the database, not in files: model defaults, MCP servers, local
agents and remote agents are all editable at runtime.


## Requirements

- JDK 25+ (built and verified on JDK 26, targeting release 25)
- Maven 3.9+
- Node 24+ for local frontend work; the Maven build downloads its own pinned Node
- A reachable PostgreSQL 13+ (uses `gen_random_uuid()`); verified on 17.9
- A reachable LiteLLM proxy serving a chat model; verified on 1.82.6

## Configuration

The datasource defaults in `src/main/resources/application.yml` point at the shared
dev database. Every field is overridable by environment variable:

| Variable | Default |
|---|---|
| `DB_HOST` | `spark-3182` |
| `DB_PORT` | `5432` |
| `DB_NAME` | `chat-frontend-test` |
| `DB_USER` | `chat-frontend-test` |
| `DB_PASSWORD` | `chat-frontend-test` |
| `LITELLM_BASE_URL` | `http://spark-3182:4000` — seed only, see below |
| `LLM_MODEL` | `gemma-4-31B-it` — seed only, see below |
| `APP_SECRET_KEY` | none — required only to store MCP server headers |

The default password is a throwaway for the shared test database. Anything real
belongs in `DB_PASSWORD`, not in the file.

### The model base configuration lives in the database

Base URL, default model and default temperature are stored in `app_setting` and
editable at runtime through `/api/settings/model`. Switching the served model is no
longer a file edit and a restart.

`LITELLM_BASE_URL` and `LLM_MODEL` are **seeds only**: written on first start when the
row is absent, and never read again. That keeps them useful for provisioning a fresh
deployment without making them the authority.

Changing the base URL clears the cached chat clients — they are built against a URL,
and a stale one keeps talking to the old endpoint.

### The model key is not configured

Users bring their own LiteLLM key. There is **no** `LITELLM_API_KEY` setting: the key
is typed into the UI, held in React state for the lifetime of the tab, and sent with
each `POST .../turns` as `X-LiteLLM-Key`. It is never written to disk on either side —
no localStorage, no database, no config file — and never logged; only a truncated
SHA-256 fingerprint appears in logs.

This forces a design that Spring AI does not offer out of the box. Its OpenAI
auto-configuration reads the key from a property and builds the model once at startup,
so all six OpenAI auto-configurations are excluded and `ChatClientFactory` builds the
client per key instead, with a small LRU cache.

Only the turn-start endpoint needs the key. The SSE stream attaches to an
already-running turn and carries no credential — which is just as well, since
`EventSource` cannot set headers.

All inference goes through the self-hosted LiteLLM proxy, which speaks the OpenAI
protocol — hence `spring-ai-starter-model-openai` with an overridden `base-url`. There
is no Anthropic path.

Tests still need a real key: supply it as `LITELLM_API_KEY` in the environment or
`-Dchatfrontend.test.model-key=…`. Without one, the model-facing tests skip rather
than fail.

### MCP server headers

`APP_SECRET_KEY` encrypts MCP server headers at rest. It has no default and the app
starts without it — the failure comes at the moment a header is actually saved or
read, as a 503 naming the variable, rather than blocking startup over a secret nobody
has stored yet. Servers configured without headers need no key at all.

The settings API is write-only for secrets: reads return the header *names* and a
masked value, never the value itself. Omitting `headers` from an update leaves the
stored ones untouched, so a client that cannot see the secret cannot erase it by
submitting the form again.

## Running

**Development** — two processes, with Vite proxying `/api` to the backend:

```bash
mvn -DskipFrontend spring-boot:run     # backend on :8080
cd frontend && npm install && npm run dev   # SPA on :5173
```

Open <http://localhost:5173>.

**Without a database server** — H2 in memory, for a demo or when Postgres is
unreachable:

```bash
java -jar target/chatfrontend-0.1.0-SNAPSHOT.jar --spring.profiles.active=memory
mvn spring-boot:run -Dspring-boot.run.profiles=memory   # dev
```

Everything is gone when the process exits. The model is still remote — this changes
where data is stored, not where inference happens, so a LiteLLM key is still needed.

The schema is Postgres-specific (`jsonb`, `bytea`, `timestamptz`), so Flyway runs
vendor-specific migrations from `db/migration/{vendor}`: `postgresql/` and `h2/` hold
the same tables with different types. **They are kept in step by hand** — that
divergence is the standing cost of two engines, and the reason this is a fallback
rather than an equal option.

Two things bite on H2 specifically: `key` and `value` are reserved words there but not
in Postgres, so the URL sets `NON_KEYWORDS=KEY,VALUE`; and `ON CONFLICT` does not
exist, so `AppSettingsService` upserts by update-then-insert.

**Packaged** — one jar serving both:

```bash
mvn clean package
java -jar target/chatfrontend-0.1.0-SNAPSHOT.jar
```

Open <http://localhost:8080>.

`-DskipFrontend` skips the Node download and npm build, which is what you want for
the backend inner loop.

## Development helpers

Two local processes back the things this app talks to. Neither is needed to start it,
but without them the tool and A2A paths have nothing to reach.

```bash
# MCP server with 13 example tools, on :3001
npx -y @modelcontextprotocol/server-everything streamableHttp

# A2A agent, on :9999 — standard library only, no SDK
python3 tools/a2a-stub-agent.py
```

Then fill the app with something to look at:

```bash
tools/seed-examples.sh          # MCP server, three local agents, the stub agent
```

The seed script is safe to re-run: anything that already exists answers 409 and is
skipped. It matters most under the `memory` profile, where every restart empties the
database.

`tools/a2a-stub-agent.py` is also the only place the A2A wire format is written down
in a form that actually works — see its comments before writing anything against
a2a-java.

## Layout

```
src/main/java/de/brodb/chatfrontend/
  chat/            ChatService, TurnRegistry, REST + SSE controllers
  engine/          ChatEvent protocol, ChatEngine
    direct/        DirectChatEngine
  persistence/     entities and repositories
  common/          HealthController, SpaWebConfig, error handling
src/main/resources/
  db/migration/    Flyway migrations
  application.yml
frontend/
  src/api/         typed REST client, EventSource wrapper
  src/features/    chat/ and history/
```

Schema is owned by Flyway; Hibernate runs with `ddl-auto: validate` and never writes
DDL.

## Notes for the next phase

- **a2a-java's wire format is not the A2A specification's.** The card declares
  `supportedInterfaces` (not `interfaces`) with `protocolBinding` (not `transport`);
  the client calls `SendMessage`, not `message/send`; and the types are
  protobuf-derived, so responses carry their variant as a field name rather than a
  `kind` discriminator, enums are spelled out (`TASK_STATE_COMPLETED`), and a text
  part is `{"text": …}`. All five are encoded in `tools/a2a-stub-agent.py`.
- **`client.sendMessage` takes its own consumer list, and an empty one wins.**
  Passing `List.of()` silently discards every response even though a consumer is
  registered on the builder — the turn ends with no text and no error.
- **The agent is fixed once a conversation has messages.** Enforced in the service
  with a 409, not just hidden in the UI: its prompt and tools shaped the history.
- **Tools belong to the agent, not the conversation.** `model_profile_mcp_server` is
  the live join table; `conversation_mcp_server` was dropped in V5.

- **The A2A client needs an explicit transport.** `a2a-java-sdk-client` alone
  compiles and cannot reach anything; pair it with
  `a2a-java-sdk-client-transport-jsonrpc` and call
  `.withTransport(JSONRPCTransport.class, new JSONRPCTransportConfigBuilder())`. The
  package is `org.a2aproject.sdk`, and card resolution is `A2A.getAgentCard(baseUrl)`
  — there is no `A2ACardResolver` on the client path.
- **Two `ChatEngine` beans exist as of phase 4.** Injecting one by type no longer
  resolves; `ChatService` selects by `ChatMode` from a map.
- **`OpenAiChatModel.Builder` needs both clients.** Given only `openAiClient`, it
  builds the async client itself from fresh `ClientOptions` with no credential and
  fails — and streaming runs on the async client. Also use `.credential(...)`, not
  `.apiKey(...)`: the SDK's validation only recognises the former.
- **Jackson 3 renamed the node classes and made coercion strict.** `TextNode` is
  `StringNode`, `fieldNames()` is `propertyNames()`, `asText()` is `asString()` — and
  `asString()` now *throws* on arrays and objects where Jackson 2 returned an empty
  string. MCP returns its tool content as an array, so this one killed whole turns
  before it was caught.
- **Convert `JsonNode` to plain Java before persisting it.** Handed a node, Hibernate
  serialises the node object itself: `{"int":true,"naN":false,…}` instead of the
  value.
- **The MCP transport takes headers via `requestBuilder(...)`.** PLAN.md §4 sketches
  `customizeRequest(b -> ...)`; no such method exists. Pass a prepared
  `HttpRequest.Builder` instead. The rest of §4's names check out:
  `HttpClientStreamableHttpTransport`, `toolsChangeConsumer`, `closeGracefully`.
- **`SPRING_AI_CHAT_MEMORY` has no foreign key to `conversation`.** It is Spring AI's
  table, keyed by a plain string, so nothing cascades. Deleting a conversation must
  clear it explicitly or the model's context for dead conversations accumulates
  forever.
- **Do not make the memory advisor a default advisor.** It demands a conversation id
  on every request, so any caller without a conversation — a connection probe, for
  instance — breaks. Attach it per turn.
- **Re-run `LiteLlmSmokeTest` whenever the proxy or served model changes.** It covers
  completion, multi-chunk streaming and tool calling — the three things the build
  order depends on. Tool calling in particular fails silently on many self-hosted
  models: the model answers in prose instead of emitting a call.
- **Boot 4 modularized auto-configuration.** A library on the classpath without its
  `spring-boot-starter-*` gets you the library and no auto-config, silently. This
  already bit Flyway once — migrations simply never ran. Add starters, not libraries.
- **Boot 4.1 ships Jackson 3** (`tools.jackson.*`, not `com.fasterxml.jackson.*`).
  PLAN.md's `ChatEvent` records use `JsonNode`; the import has moved.
- **Only one chat model actually works.** `google/gemma-4-12B-it` and
  `qwen-3_6-multimodal` are advertised by LiteLLM but dead at the backend, so the
  model-profile UI must not present the raw `/v1/models` list as if it were usable.
- **`message_end` must be emitted after the row is written, not before.** The client
  closes its stream on that event and refetches, so anything still uncommitted is
  simply missing — the finished answer vanishes off the screen. `ChatService` holds
  the event back and re-emits it after persisting. The client also waits for the
  refetch before dropping the streamed text, so there is no frame in which the answer
  exists nowhere.
- **Spring AI reports `_UNKNOWN` as the finish reason** on the many streaming chunks
  that carry none. Taking it verbatim overwrites the real reason from the final
  chunk.
- **A2A needs a transport artifact.** `a2a-java-sdk-client` alone is not enough;
  pair it with `a2a-java-sdk-client-transport-jsonrpc` (group `org.a2aproject.sdk`,
  version `1.2.0.Final`).
- **Tests currently run against the live dev database and the live proxy.** That is
  fine for a smoke test and will not stay fine. PLAN.md says H2, but the schema uses
  `jsonb`, `bytea` and Postgres-specific DDL that H2 will not accept, and
  Testcontainers needs Docker, which is not installed on this machine. Simplest path
  is a second Postgres database on `spark-3182` plus a `test` profile.
