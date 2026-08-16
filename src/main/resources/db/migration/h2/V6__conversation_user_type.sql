-- H2 mirror of the Postgres file.

alter table conversation add column user_type varchar(20);

alter table conversation add constraint conversation_user_type_ck
    check (user_type is null or user_type in ('ENDKUNDE', 'MITARBEITER'));
