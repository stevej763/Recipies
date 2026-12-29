-- A recipe read from a link, pasted text or (later) a photo, waiting for the user to check it.
-- Nothing joins the collection until Save. Deleted on save, on discard, or after 7 days.
create table import_draft (
    id           uuid primary key,
    household_id uuid not null references household (id) on delete cascade,
    kind         text not null check (kind in ('link', 'text', 'photo')),
    source_url   text,
    source_text  text,
    photo_key    text,
    draft        jsonb not null,
    created_at   timestamptz not null default now()
);

create index import_draft_household on import_draft (household_id, created_at);
create index import_draft_created on import_draft (created_at);
