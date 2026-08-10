-- H2 mirror of the Postgres file.

create table app_setting (
    key        varchar(255) primary key,
    value      varchar(8000),
    updated_at timestamp with time zone not null default current_timestamp
);
