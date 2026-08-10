-- Deployment-wide settings that must survive a restart and be changeable
-- without one. Until now the model base configuration lived only in
-- application.yml, so switching models meant editing a file and restarting.
--
-- Deliberately a key/value table rather than a one-row typed table: the set of
-- settings will grow, and adding a key should not mean a migration each time.
-- Values are text; callers parse. Nothing here is secret -- secrets keep going
-- through SecretCipher into their own columns.

create table app_setting (
    key        text primary key,
    value      text,
    updated_at timestamptz not null default now()
);
