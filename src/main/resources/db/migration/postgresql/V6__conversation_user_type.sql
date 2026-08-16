-- Which kind of user a conversation belongs to (PLAN.md §13).
--
-- Pinned on the first turn and never changed afterwards, for the same reason
-- the agent is: the answers already given were produced under this identity,
-- and re-labelling them later would misdescribe what happened.
--
-- Nullable: a conversation started anonymously has no user type, and that is a
-- real state rather than a missing value.

alter table conversation add column user_type text;

alter table conversation add constraint conversation_user_type_ck
    check (user_type is null or user_type in ('ENDKUNDE', 'MITARBEITER'));
