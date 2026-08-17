# ChatFrontend — Implementation Plan

An AI chat application with chat history, a settings menu, runtime-configurable MCP
servers, and two operating modes:

- **Direct mode** — this app owns the agent loop. You pick a model and a set of MCP
  servers; the backend calls the model and executes MCP tools.
- **A2A mode** — this app is a thin client. The user turn is delegated to a remote
  A2A agent, which owns its own model and tools. No local model call.

---

## 1. Stack

| Layer | Choice | Notes |
|---|---|---|
| Runtime | Java 25 (min. 21) | Virtual threads carry blocking MCP calls; JEP 491 (JDK 24+) removed the `synchronized` pinning problem, which matters here |
| Framework | Spring Boot 4.1.0 / Spring Framework 7.0.x | Released 2026-06-10 |
| Web | Spring WebMVC (servlet, async) | SSE via async servlet requests |
| AI | Spring AI 2.0.0 | GA 2026-06-12; requires Boot 4.0/4.1 + Framework 7 |
| MCP | `spring-ai-starter-mcp-client` (auto-config **disabled**) | See §4 — we drive the client lifecycle ourselves |
| A2A | `org.a2aproject.sdk:a2a-java-sdk-client` | Client side only; wired manually |
| DB | PostgreSQL 16 + Flyway | H2 for tests |
| Frontend | React 19 + TypeScript + Vite | TanStack Query, native `EventSource` |
| Model | `gemma-4-31B-it` via LiteLLM | Self-hosted at `llm.example.internal:4000`; OpenAI-compatible, so Spring AI's OpenAI starter with an overridden `base-url` |

Single user, no authentication. Schema still carries an `owner` column from day one so
adding auth later is additive rather than a migration.

Multi-user is **deferred, not dropped** (confirmed 2026-08-08). Until it lands,
everything is written with `owner = 'local'`: anyone who can reach the app sees every
conversation, regardless of whose model key was used to produce it. Keep new tables
and queries owner-scoped so that turning this on stays a change of filter, not a
rewrite.

### The model backend

All inference goes through the self-hosted LiteLLM proxy at `llm.example.internal:4000`. There
is no Anthropic path — `model_profile.provider` exists in the schema so one could be
added later, but nothing reads it yet.

**Users supply their own key.** It is entered in the UI, kept in memory for the
session, and sent per turn as `X-LiteLLM-Key`; it is never persisted or logged. This
is a third instance of the constraint in §2 — Spring AI's OpenAI auto-configuration is
startup-only, just like its MCP client configuration — so the OpenAI
auto-configurations are excluded and `ChatClientFactory` owns client construction.
Keep that isolated: no `OpenAIClient` references outside `engine/direct/`.

Verified against the live proxy on 2026-08-08 (`LiteLlmSmokeTest`):

| Model | Chat | Streaming | Tool calling |
|---|---|---|---|
| `gemma-4-31B-it` (= the `default` alias) | yes | yes, multi-chunk | **yes** |
| `google/gemma-4-12B-it` | no — backend vLLM on `:8002` refuses connections | | |
| `qwen-3_6-multimodal` | no — registered in LiteLLM, not loaded on the backend | | |

`bge-m3` and `multilingual-e5-large` are also served for embeddings; nothing uses them
yet, so embedding auto-configuration is switched off.

That tool-calling result is the important one: it is what makes phases 2–3 viable at
all. Re-run `LiteLlmSmokeTest` after any change to the proxy or the served model —
plenty of locally-hosted models either lack function calling or emit it unreliably,
and the failure mode is silent (the model answers in prose instead of calling).

### Dependencies

```xml
<dependency>
  <groupId>org.springframework.ai</groupId>
  <artifactId>spring-ai-starter-model-openai</artifactId>
</dependency>
<dependency>
  <groupId>org.springframework.ai</groupId>
  <artifactId>spring-ai-starter-mcp-client</artifactId>
</dependency>
<dependency>
  <groupId>org.springframework.ai</groupId>
  <artifactId>spring-ai-starter-model-chat-memory-repository-jdbc</artifactId>
</dependency>
<dependency>
  <groupId>org.a2aproject.sdk</groupId>
  <artifactId>a2a-java-sdk-client</artifactId>
</dependency>
```

Managed by the `spring-ai-bom` at 2.0.0. Verify the exact `spring-ai-a2a`-adjacent
artifact ids against Maven Central when you start — the A2A SDK is young and its
coordinates have moved before.

---

## 2. The one constraint that shapes the design

**Spring AI's MCP client auto-configuration is startup-only.** Clients are constructed
during the auto-configuration phase from `application.yml` (or a Claude-Desktop-format
JSON file) and live for the lifetime of the context. The reference documentation is
explicit that adding or removing servers at runtime is not supported.

The settings menu requires exactly that. So:

> We do **not** use `spring.ai.mcp.client.*` auto-configuration as the backbone.
> We set `spring.ai.mcp.client.enabled=false` and own `McpSyncClient` lifecycles
> in a custom registry (§4).

We still depend on the starter, because we want its transports, its
`ToolCallback` adapters, and its Micrometer instrumentation — we just don't want its
bean lifecycle. Isolate all of this behind one interface so a future Spring AI release
that adds dynamic registration is a swap, not a rewrite.

The second constraint: `spring-ai-community/spring-ai-a2a` is **server-side only** — it
exposes *your* Spring AI agent as an A2A server. That is the opposite direction from
what we need. It is, however, exactly the right library if you later want this app to
be callable as an agent itself; note it as a future feature, not a dependency now.

---

## 3. Architecture

```
                         ┌──────────────────────────────┐
  React SPA ── REST ────▶ │  Conversation / Settings API │
      │                   └──────────────┬───────────────┘
      │                                  │
      └──── SSE ──────────▶ TurnRegistry ─┤  (turnId → Sinks.Many<ChatEvent>)
                                          │
                                  ┌───────▼────────┐
                                  │   ChatEngine   │   (interface)
                                  └───┬────────┬───┘
                     ┌────────────────┘        └──────────────┐
             ┌───────▼─────────┐                     ┌────────▼────────┐
             │ DirectChatEngine│                     │  A2aChatEngine  │
             │  ChatClient     │                     │  a2a-java client│
             │  + ToolCallbacks│                     │  + AgentCard    │
             └───────┬─────────┘                     └────────┬────────┘
                     │                                        │
           ┌─────────▼──────────┐                    ┌────────▼────────┐
           │ McpConnectionRegistry│                  │ A2aAgentRegistry│
           │  (custom lifecycle)  │                  │  (card cache)   │
           └─────────┬──────────┘                    └─────────────────┘
                     │  Streamable HTTP / SSE
              ┌──────▼──────┐
              │ MCP servers │
              └─────────────┘
```

### Package layout

```
de.brodb.chatfrontend
├─ chat/         conversations, messages, turn lifecycle, SSE controller
├─ engine/       ChatEngine interface, ChatEvent protocol
│   ├─ direct/   DirectChatEngine, tool-call event decorator
│   └─ a2a/      A2aChatEngine, event mapping
├─ mcp/          McpConnectionRegistry, McpConnection, health checks
├─ agents/       A2aAgentRegistry, AgentCard resolution + cache
├─ settings/     CRUD for mcp servers, model profiles, a2a agents
├─ persistence/  entities, repositories, Flyway migrations
└─ common/       secret encryption, error taxonomy, config
```

### The unified event protocol

Both engines emit the same event stream. This is the single most important design
decision in the app — it keeps the frontend from forking into two renderers.

```java
public sealed interface ChatEvent {
    record MessageStart(String messageId)                                  implements ChatEvent {}
    record TextDelta(String text)                                          implements ChatEvent {}
    record ThinkingDelta(String text)                                      implements ChatEvent {}
    record ToolCall(String id, String server, String tool, JsonNode args)   implements ChatEvent {}
    record ToolResult(String id, boolean ok, JsonNode result, long millis)  implements ChatEvent {}
    record TaskStatus(String taskId, String state)                         implements ChatEvent {}  // A2A
    record Artifact(String id, String name, String mediaType, String href) implements ChatEvent {}  // A2A
    record Usage(int inputTokens, int outputTokens)                        implements ChatEvent {}
    record Failure(String code, String message)                            implements ChatEvent {}
    record MessageEnd(String messageId, String finishReason)               implements ChatEvent {}
}
```

Direct mode never emits `TaskStatus`; A2A mode rarely emits `ToolCall` (only if the
remote agent reports its tool use). The frontend tolerates absence rather than
branching on mode.

```java
public interface ChatEngine {
    Flux<ChatEvent> stream(ChatTurn turn);
}
```

---

## 4. MCP connection registry (the hard part)

This is custom infrastructure. Budget for it accordingly — it is the largest single
piece of non-obvious backend work in the project.

### Connection state

```java
final class McpConnection {
    private final McpServerConfig config;
    private volatile McpSyncClient client;
    private volatile Status status;          // DISCONNECTED, CONNECTING, READY, FAILED
    private volatile String lastError;
    private volatile List<McpSchema.Tool> tools;   // cached tool list
    private volatile Instant lastCheckedAt;
    private final ReentrantLock reconnectLock = new ReentrantLock();
}
```

### Building a client by hand

```java
var transport = HttpClientStreamableHttpTransport.builder(config.url())
        .customizeRequest(b -> config.headers().forEach(b::header))
        .build();

var client = McpClient.sync(transport)
        .requestTimeout(Duration.ofSeconds(30))
        .clientInfo(new Implementation("chatfrontend", "1.0.0"))
        .build();

client.initialize();
```

> **Verify the transport builder class name against the Spring AI 2.0.0 javadoc when
> you implement this.** The WebMVC/WebFlux transports moved out of the MCP Java SDK
> into Spring AI in 2.0, and SSE was deprecated in favour of streamable HTTP. Do not
> trust this snippet (or any blog post) over the shipped javadoc.

### Lifecycle rules

- **Startup must not block on MCP servers.** Load enabled configs from the DB in an
  `ApplicationReadyEvent` listener and connect on a bounded executor. A dead MCP server
  must never prevent the app from booting — it shows as `FAILED` in settings instead.
- **Mutations are idempotent.** `add / update / remove / test / reconnect` all take the
  per-connection lock, close any existing client, then rebuild. Never leak a client.
- **`@PreDestroy` closes everything.** Wrap each close in try/catch — one hung server
  must not stall shutdown.
- **Handle `notifications/tools/list_changed`.** Register a consumer that invalidates
  the cached tool list. Otherwise a server that gains a tool mid-session is invisible
  until restart.
- **Scheduled health check** (every 60s): ping each `READY` connection, demote to
  `FAILED` on error, attempt reconnect with exponential backoff.

### Producing tool callbacks per turn

```java
public List<ToolCallback> toolCallbacksFor(Set<String> serverIds) { ... }
```

Two concerns:

1. **Name collisions.** Two servers both exposing `search` will collide. Prefix with the
   server key (`filesystem__read_file`) via `McpToolNamePrefixGenerator`, and keep the
   mapping so you can render the un-prefixed name in the UI.
2. **Event visibility.** `ToolCallingAdvisor` is auto-registered in Spring AI 2.0 and
   runs the tool loop internally — you don't see the calls. Wrap each callback in a
   decorator that publishes `ToolCall` / `ToolResult` into the turn's sink:

```java
record ObservingToolCallback(ToolCallback delegate, String server, Sinks.Many<ChatEvent> sink)
        implements ToolCallback {
    @Override public String call(String input, ToolContext ctx) {
        var id = UUID.randomUUID().toString();
        sink.tryEmitNext(new ToolCall(id, server, delegate.getToolDefinition().name(), parse(input)));
        long t0 = System.nanoTime();
        try {
            var out = delegate.call(input, ctx);
            sink.tryEmitNext(new ToolResult(id, true, parse(out), ms(t0)));
            return out;
        } catch (Exception e) {
            sink.tryEmitNext(new ToolResult(id, false, error(e), ms(t0)));
            throw e;
        }
    }
}
```

If this proves awkward, the fallback is to disable auto-registration
(`spring.ai.chat.client.tool-calling.enabled=false`) and run your own tool loop. Try
the decorator first — it is far less code.

3. **Truncate large tool outputs.** An MCP server returning a 200 KB file will blow the
   context window and the bill. Cap at ~25 K characters with a clear truncation marker.

---

## 5. Direct mode

```java
var chatClient = chatClientBuilder
        .defaultOptions(profile.toChatOptions())      // model, maxTokens, effort
        .build();

chatClient.prompt()
        .system(profile.systemPrompt())
        .user(turn.text())
        .tools(observingCallbacks)                     // per-request, not default
        .advisors(a -> a
            .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
            .param(ChatMemory.CONVERSATION_ID, turn.conversationId().toString()))
        .stream()
        .chatResponse()
        .subscribe(resp -> sink.tryEmitNext(toTextDelta(resp)), ...);
```

Notes:

- `ChatMemory.CONVERSATION_ID` is **mandatory** when a memory advisor is attached —
  omitting it throws `IllegalArgumentException`. Bug source; set it centrally.
- `.stream().chatResponse()` (not `.content()`) so you get usage metadata and finish
  reasons alongside the text.
- Use `MessageWindowChatMemory` over `JdbcChatMemoryRepository`, capped at N messages,
  so long conversations don't grow unbounded.
- **Model options are whatever LiteLLM forwards.** Options travel as OpenAI request
  fields, and LiteLLM passes through what the backend understands and silently drops
  the rest. `temperature` and `max_tokens` are safe; anything more exotic needs
  checking against the served model rather than assumed. The Anthropic
  thinking/effort question the earlier draft raised no longer applies.

### Two stores, deliberately

- `SPRING_AI_CHAT_MEMORY` (Spring AI's table) is the **model's** context window.
- Your own `message` + `tool_invocation` tables are the **UI's** source of truth —
  they carry tool calls, timings, mode, and errors that chat memory does not model.

The duplication is intentional. Don't try to serve the UI from chat memory.

---

## 6. A2A mode (pure delegation)

No local model call. The backend resolves the agent's card, forwards the turn, and maps
the agent's event stream onto the same `ChatEvent` protocol.

The sketch below was **corrected against the shipped 1.2.0.Final jars** — the
original draft had the wrong package, the wrong card resolver and no transport.

```java
// Package is org.a2aproject.sdk, not io.a2a. A2A is a facade; there is no
// A2ACardResolver.builder() on the client path.
AgentCard card = A2A.getAgentCard(agent.baseUrl());   // /.well-known/agent-card.json

var client = Client.builder(card)
        // Mandatory. a2a-java-sdk-client alone has no transport, so a client
        // built without this cannot reach anything.
        .withTransport(JSONRPCTransport.class, new JSONRPCTransportConfigBuilder())
        .clientConfig(config)
        .addConsumer((event, c) -> sink.tryEmitNext(map(event)))
        .streamingErrorHandler(err -> sink.tryEmitNext(new Failure("a2a", err.getMessage())))
        .build();

client.sendMessage(A2A.toUserMessage(text), List.of(consumer), errorHandler, null);
```

Events arrive as `ClientEvent`: `MessageEvent` (getMessage), `TaskEvent` (getTask)
and `TaskUpdateEvent` (getTask + getUpdateEvent). Cancellation is
`client.cancelTask(new CancelTaskParams(taskId), null)`.

Key behaviours:

- **Streaming is automatic when advertised.** The SDK uses streaming if both sides
  support it and falls back to a single non-streaming response otherwise. The UI must
  handle both — show a spinner with task status rather than a token stream when the
  card doesn't advertise streaming.
- **Persist `taskId` and `contextId` on the conversation.** Follow-up turns continue the
  same task instead of starting a new one. This is what makes A2A conversations feel
  continuous.
- **Cancel maps to `cancelTask()`,** not just disposing the local subscription.
- **Artifacts need a home.** A2A agents return artifacts (files, structured payloads).
  Store them, expose `GET /api/artifacts/{id}`, and render a download chip in the UI.
- **Cache the AgentCard** with a manual refresh button in settings. Cards change; you
  don't want to fetch one per turn.

---

## 7. Persistence

```sql
conversation(id uuid pk, title text, mode text,            -- DIRECT | A2A
             model_profile_id uuid, a2a_agent_id uuid,
             a2a_task_id text, a2a_context_id text,
             created_at, updated_at, archived bool)

message(id uuid pk, conversation_id uuid fk, seq int,
        role text, content jsonb, finish_reason text, created_at,
        unique(conversation_id, seq))

tool_invocation(id uuid pk, message_id uuid fk, server_key text,
                tool_name text, args jsonb, result jsonb,
                ok bool, duration_ms int)

mcp_server(id uuid pk, key text unique, display_name text,
           transport text,                                  -- STREAMABLE_HTTP | SSE
           url text, headers_encrypted text, enabled bool, created_at)

model_profile(id uuid pk, name text, provider text, model_id text,
              system_prompt text, temperature real, max_tokens int,
              effort text, mcp_server_ids uuid[])

a2a_agent(id uuid pk, name text, base_url text, auth_type text,
          credential_encrypted text, cached_card jsonb, card_fetched_at)

artifact(id uuid pk, conversation_id uuid fk, name text,
         media_type text, bytes bytea, created_at)
```

Plus Spring AI's `SPRING_AI_CHAT_MEMORY` table — bring its DDL into Flyway rather than
letting Spring AI auto-initialize it, so migrations stay in one place.

**Secrets.** No auth doesn't mean plaintext bearer tokens. Encrypt `headers_encrypted`
and `credential_encrypted` with Spring Security Crypto's `TextEncryptor`, key from an
`APP_SECRET_KEY` environment variable. The settings API is **write-only** for secret
fields — reads return `"••••••••"`, never the value.

---

## 8. API surface

```
GET    /api/conversations                       list (id, title, mode, updatedAt)
POST   /api/conversations                       create
GET    /api/conversations/{id}
PATCH  /api/conversations/{id}                  rename / archive / switch mode
DELETE /api/conversations/{id}
GET    /api/conversations/{id}/messages         paged history

POST   /api/conversations/{id}/turns            → 202 { turnId }
GET    /api/turns/{turnId}/stream               SSE
POST   /api/turns/{turnId}/cancel

GET    /api/settings/mcp-servers
POST   /api/settings/mcp-servers
PUT    /api/settings/mcp-servers/{id}
DELETE /api/settings/mcp-servers/{id}
POST   /api/settings/mcp-servers/{id}/test      connect + list tools, don't persist
GET    /api/settings/mcp-servers/{id}/tools     from the live connection
POST   /api/settings/mcp-servers/{id}/reconnect

GET    /api/settings/model-profiles             (+ POST/PUT/DELETE)
GET    /api/settings/a2a-agents                 (+ POST/PUT/DELETE)
POST   /api/settings/a2a-agents/{id}/refresh-card

GET    /api/artifacts/{id}
GET    /api/health/connections                  MCP + A2A status board
```

**Why POST-then-GET-SSE rather than streaming the POST response:** `EventSource` cannot
issue a POST, and separating them lets the client reconnect to an in-flight turn after
a dropped connection or a page reload. The turn lives in `TurnRegistry`, not in the HTTP
request. If you'd rather skip that and use `fetch` + `ReadableStream` (which does allow
POST), you lose reconnect but save a round trip — a reasonable trade for v1.

---

## 9. Streaming mechanics in WebMVC

Spring AI hands you a `Flux`. Spring MVC supports reactive return types on async
servlet requests, but the cleanest structure decouples the turn from the connection:

1. `POST /turns` creates a `Sinks.Many<ChatEvent>` (multicast, `onBackpressureBuffer`
   with a bounded cap) and registers it in `TurnRegistry` under a `turnId`.
2. The engine runs on a bounded executor, publishing into the sink.
3. `GET /turns/{id}/stream` returns an `SseEmitter`, subscribes to the sink, and pumps
   events out.

Configuration:

```yaml
spring:
  mvc:
    async:
      request-timeout: 0        # SSE connections must not time out
  threads:
    virtual:
      enabled: true             # blocking MCP calls ride virtual threads
```

- Emit a `:heartbeat` comment every 15 s. Corporate proxies and nginx will kill an idle
  SSE stream, and `proxy_buffering off;` is required in front of this app.
- On sink overflow, fail the turn loudly — silently dropping text deltas produces
  corrupted messages that look like model errors.
- Persist the assistant message on completion, **and** persist the partial on cancel or
  error. Losing half a long response to a dropped connection is the worst failure mode
  in a chat app.

---

## 10. Frontend

```
src/
├─ api/            typed REST client, EventSource wrapper
├─ features/
│   ├─ chat/       MessageList, Composer, StreamingMessage, ToolCallCard
│   ├─ history/    ConversationSidebar
│   └─ settings/   McpServerForm, ModelProfileForm, A2aAgentForm, ConnectionHealth
├─ routes/         / , /c/:id , /settings/{mcp,models,agents}
└─ lib/            markdown + syntax highlighting, event reducer
```

- **Streaming render.** Accumulate deltas in a `useRef` buffer and flush to state on
  `requestAnimationFrame`. Setting state per token will melt the render loop on long
  responses.
- **One reducer for both modes.** Feed `ChatEvent`s into a single reducer that builds
  the message model. Mode differences show up as absent event types, not as branches.
- **Tool calls** render as collapsible cards: server badge, tool name, args, result,
  duration. This is the main thing that makes MCP feel real to the user.
- **Composer mode switch.** Direct mode shows model chip + MCP server chips (toggleable
  per conversation). A2A mode shows the agent picker and its advertised skills from the
  cached card.
- **Settings → MCP server form:** name, URL, transport, headers (key/value rows), and a
  **Test connection** button that shows the discovered tool list before saving. This
  single button is worth more than any amount of error-message polish.
- **Dev:** Vite proxies `/api` → `localhost:8080`.
  **Prod:** `npm run build`, copy `dist/` into `src/main/resources/static` via the
  frontend build plugin; add a controller forwarding unknown paths to `index.html`.

---

## 11. Build order

Each phase ends with something demonstrable. Do not reorder 1 before 0.

| Phase | Deliverable | De-risks |
|---|---|---|
| **0** | Boot 4.1 app + Postgres + Flyway + Vite SPA + proxy + static serving. `/health` renders in the browser. | Toolchain, Boot 4 / Framework 7 novelty |
| **1** | Direct chat, **no tools**: ChatClient → Anthropic, SSE streaming, conversation + message persistence, history sidebar. | The whole streaming spine. Highest-risk piece, done first |
| **2** | MCP registry + settings CRUD + Test connection + tool listing. Not yet wired into chat. | The custom-lifecycle work, in isolation |
| **3** | Tools in the loop: per-turn `ToolCallback`s, observing decorator, tool-call UI. | Tool event visibility |
| **4** | A2A mode: agent registry, card resolution, delegation engine, task/artifact events, mode switch. | Second engine against a stable event protocol |
| **5** | Hardening: cancel, reconnect, secret encryption, error taxonomy, health checks, `tools/list_changed`, output truncation, Micrometer/OTel spans. | Production readiness |

Phase 1 is the one that matters. If SSE + Spring AI streaming + persistence works
end-to-end with a single hardcoded model and zero tools, everything after it is
additive. If you start with the MCP registry, you'll debug two unknowns at once.

---

## 12. Risks and open questions

1. **The MCP registry is unsupported territory.** Spring AI's own docs point at static
   configuration. Expect API drift across 2.x minors. Mitigation: one interface, one
   package, no `McpSyncClient` references outside `mcp/`.
2. **Class names in this document were unverified.** Checked against the shipped 2.0.0
   jars while building phase 2: `HttpClientStreamableHttpTransport`,
   `toolsChangeConsumer`, `listTools`, `ping` and `closeGracefully` all exist as
   described. One correction — headers go through `requestBuilder(HttpRequest.Builder)`,
   not the `customizeRequest(...)` sketched in §4, which does not exist. The tool-name
   prefix generator exists as described (`McpToolNamePrefixGenerator`), but phase 3
   passes `SyncMcpToolCallback.builder().prefixedToolName(...)` our own server key
   instead: it is what the user typed, it is stable, and it keeps the mapping under
   our control for the UI.
3. **The model backend is a single point of failure.** Two of the three chat models
   LiteLLM advertises are already broken at the backend, and the app has no fallback:
   if `gemma-4-31B-it` goes the same way, every turn fails. Cheap mitigation is a
   clear error surfaced from `Failure`, not a retry loop.
4. **`a2a-java` is young.** Client docs reference 1.2.0 Final; the SDK has already
   reshuffled coordinates once. Pin the version and isolate behind `A2aChatEngine`.
5. ~~**Tool-call event visibility**~~ — resolved in phase 3. The decorator works
   inside the auto-registered `ToolCallingAdvisor`; no hand-rolled tool loop was
   needed. Tool events are published into a side sink and merged back into the
   response stream, which the sink's completion ties to the model flux finishing.
6. **SSE through proxies.** Needs `proxy_buffering off` and a heartbeat. Will look like
   a mysterious hang in staging if missed.
7. **Remote-only MCP limits the server catalogue.** Many published MCP servers are stdio
   only. If that bites, the escalation path is a stdio allowlist maintained server-side
   (deliberately excluded from v1 — spawning processes from a settings form is arbitrary
   code execution).

---

## 13. User sessions (planned)

Two session types, Endkunde and Mitarbeiter, each becoming a Bearer token sent to
agents and tools. Anonymous is a third state in which the header is simply absent.
The first implementation makes the token `username + sha256(password)`; it will later
be a JWT issued elsewhere, so the mechanism is abstract from the start:

```java
interface SessionTokenFactory {
    Optional<String> bearerToken(UserSession session);   // empty = send no header
}
```

Sessions live in memory only, so a restart forces everyone to sign in again — that is
a requirement, not an accident of implementation. A conversation pins its user type on
the first turn, alongside the agent it already pins.

### The architecture question, settled

Whether a per-session token could reach MCP servers was the open risk: connections are
cached **per server** and built with static headers, so a token that varies per session
seemed to force caching per (server × session).

It does not. Verified against the shipped 2.0.0 jars:

| Step | What carries the token |
|---|---|
| Per turn | `ChatClient…toolContext(Map)` |
| Key | `McpTransportContext.KEY` = `"MCP_TRANSPORT_CONTEXT"` |
| Into the tool | `SyncMcpToolCallback.call(input, ToolContext)` |
| Onto the request | `McpSyncHttpClientRequestCustomizer.customize(builder, method, uri, body, context)` |

The customizer runs **per request**, so one cached connection serves every session —
that part held. The route the token takes to reach it did not: neither
`McpClient.SyncSpec` nor the tool callback accepts anything per call. The sync client
takes a `Supplier<McpTransportContext>`, but only through a constructor the builder
does not expose.

What works instead: `ObservingToolCallback` already wraps every tool call and
delegates synchronously, so it establishes the token on exactly the thread that then
performs the request (`ToolCallCredentials`), and the customizer reads it there. Not
elegant, but sound for the same reason — no value outlives a call.

A2A is simpler: `ClientCallContext` takes headers directly, so no thread-local is
involved there.

Both are verified on the wire, not in the code: a logging proxy in front of the MCP
server and the stub agent both recorded `Authorization: Bearer …` for a signed-in
turn and no header at all for an anonymous one.

---

## Sources

- [Spring Boot 4.1.0 available now](https://spring.io/blog/2026/06/10/spring-boot-4/)
- [Spring AI 2.0.0 GA Available Now](https://spring.io/blog/2026/06/12/spring-ai-2-0-0-GA-available-now/)
- [Model Context Protocol (MCP) — Spring AI Reference](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-overview.html)
- [MCP Client Boot Starters — Spring AI Reference](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-client-boot-starter-docs.html)
- [Chat Client API — Spring AI Reference](https://docs.spring.io/spring-ai/reference/api/chatclient.html)
- [Chat Memory — Spring AI Reference](https://docs.spring.io/spring-ai/reference/api/chat-memory.html)
- [a2aproject/a2a-java — Official Java SDK for A2A](https://github.com/a2aproject/a2a-java)
- [A2A Java SDK — Client Guide](https://a2aproject.github.io/a2a-java/1_2_0_Final/client/)
- [spring-ai-community/spring-ai-a2a](https://github.com/spring-ai-community/spring-ai-a2a) (server-side; future work)
- [Spring Boot 4.1 Release Notes](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.1-Release-Notes)
