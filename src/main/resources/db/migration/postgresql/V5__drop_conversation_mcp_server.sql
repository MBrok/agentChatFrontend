-- Tools are chosen on the agent, not per conversation (model_profile_mcp_server
-- from V1 carries that now), so this table has no reader left.
--
-- V3 stays where it is: an applied migration is history and is never edited.
-- This drops what it created, which is the only honest way to undo it.

drop table if exists conversation_mcp_server;
