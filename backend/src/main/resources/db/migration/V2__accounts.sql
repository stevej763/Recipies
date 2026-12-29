-- Accounts. Every user gets a household at sign-up, and personal data will belong to the household.

-- Email is unique without regard to case. It is text with an index on lower(email), rather than citext,
-- because the JDBC driver sends strings as varchar and a citext column would then compare with case.
create table app_user (
    id            uuid primary key,
    email         text not null,
    password_hash text not null,
    display_name  text,
    created_at    timestamptz not null default now()
);

create unique index app_user_email_idx on app_user (lower(email));

create table household (
    id         uuid primary key,
    name       text not null,
    created_at timestamptz not null default now()
);

create table household_member (
    household_id uuid not null references household (id),
    user_id      uuid not null references app_user (id),
    role         text not null check (role in ('owner', 'member')),
    primary key (household_id, user_id)
);

create index household_member_user_idx on household_member (user_id);

-- Server-side sessions, from spring-session-jdbc 4.2's schema-postgresql.sql.
-- PRINCIPAL_NAME holds the user's id, so a password change can end their other sessions.
create table spring_session (
    primary_id            char(36) not null,
    session_id            char(36) not null,
    creation_time         bigint not null,
    last_access_time      bigint not null,
    max_inactive_interval int not null,
    expiry_time           bigint not null,
    principal_name        varchar(100),
    constraint spring_session_pk primary key (primary_id)
);

create unique index spring_session_ix1 on spring_session (session_id);
create index spring_session_ix2 on spring_session (expiry_time);
create index spring_session_ix3 on spring_session (principal_name);

create table spring_session_attributes (
    session_primary_id char(36) not null,
    attribute_name     varchar(200) not null,
    attribute_bytes    bytea not null,
    constraint spring_session_attributes_pk primary key (session_primary_id, attribute_name),
    constraint spring_session_attributes_fk foreign key (session_primary_id)
        references spring_session (primary_id) on delete cascade
);
