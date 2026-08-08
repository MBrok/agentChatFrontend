-- Spring AI's own chat-memory table: the model's context window.
--
-- Taken verbatim from schema-postgresql.sql inside
-- spring-ai-model-chat-memory-repository-jdbc-2.0.0.jar, so that Flyway owns
-- every table in this database and `initialize-schema: never` can be set.
-- Copy it from the jar again on upgrade rather than editing it by hand; the
-- 2.0 version added `sequence_id`, which older documentation does not show.
--
-- This is deliberately separate from our own `message` table (PLAN.md §5): this
-- one feeds the model, `message` feeds the UI and carries tool calls, timings
-- and errors that chat memory does not model.

CREATE TABLE IF NOT EXISTS SPRING_AI_CHAT_MEMORY (
    conversation_id VARCHAR(36) NOT NULL,
    content TEXT NOT NULL,
    type VARCHAR(10) NOT NULL CHECK (type IN ('USER', 'ASSISTANT', 'SYSTEM', 'TOOL')),
    "timestamp" TIMESTAMP NOT NULL,
    sequence_id BIGINT NOT NULL
    );

CREATE INDEX IF NOT EXISTS SPRING_AI_CHAT_MEMORY_CONVERSATION_ID_TIMESTAMP_IDX
ON SPRING_AI_CHAT_MEMORY(conversation_id, "timestamp");

CREATE INDEX IF NOT EXISTS SPRING_AI_CHAT_MEMORY_CONVERSATION_ID_SEQUENCE_ID_IDX
ON SPRING_AI_CHAT_MEMORY(conversation_id, sequence_id);
