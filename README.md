# ChatFrontend

AI chat app with chat history, runtime-configurable MCP servers, and two operating
modes (direct agent loop / A2A delegation). See [PLAN.md](PLAN.md) for the design and
the phased build order.

**Status: phase 0 complete** — Boot 4.1 + Postgres + Flyway + Vite SPA, verified in
both dev and packaged modes, with the LiteLLM model backend wired and smoke-tested
for completion, streaming and tool calling. Phase 1 (direct chat, no tools) is next.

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
| `LITELLM_BASE_URL` | `http://spark-3182:4000` |
| `LITELLM_API_KEY` | **required, no default** |
| `LLM_MODEL` | `gemma-4-31B-it` |

The default password is a throwaway for the shared test database. Anything real
belongs in `DB_PASSWORD`, not in the file.

`LITELLM_API_KEY` deliberately has no default: the app fails at startup without it
rather than at the first user turn. It is already exported in the shell here.

All inference goes through the self-hosted LiteLLM proxy, which speaks the OpenAI
protocol — hence `spring-ai-starter-model-openai` with an overridden `base-url`. There
is no Anthropic path.

## Running

**Development** — two processes, with Vite proxying `/api` to the backend:

```bash
mvn -DskipFrontend spring-boot:run     # backend on :8080
cd frontend && npm install && npm run dev   # SPA on :5173
```

Open <http://localhost:5173>.

**Packaged** — one jar serving both:

```bash
mvn clean package
java -jar target/chatfrontend-0.1.0-SNAPSHOT.jar
```

Open <http://localhost:8080>.

`-DskipFrontend` skips the Node download and npm build, which is what you want for
the backend inner loop.

## Layout

```
src/main/java/de/brodb/chatfrontend/
  common/          HealthController, SpaWebConfig
src/main/resources/
  db/migration/    Flyway migrations (V1__baseline.sql)
  application.yml
frontend/
  src/api/         typed REST client
  src/App.tsx      phase 0 health shell
```

Schema is owned by Flyway; Hibernate runs with `ddl-auto: validate` and never writes
DDL.

## Notes for the next phase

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
- **`SPRING_AI_CHAT_MEMORY` DDL** is deliberately not in `V1`. Take it from the
  shipped Spring AI 2.0 jar rather than from documentation, then set
  `spring.ai.chat.memory.repository.jdbc.initialize-schema=never`.
- **A2A needs a transport artifact.** `a2a-java-sdk-client` alone is not enough;
  pair it with `a2a-java-sdk-client-transport-jsonrpc` (group `org.a2aproject.sdk`,
  version `1.2.0.Final`).
- **Tests currently run against the live dev database and the live proxy.** That is
  fine for a smoke test and will not stay fine. PLAN.md says H2, but the schema uses
  `jsonb`, `bytea` and Postgres-specific DDL that H2 will not accept, and
  Testcontainers needs Docker, which is not installed on this machine. Simplest path
  is a second Postgres database on `spark-3182` plus a `test` profile.
