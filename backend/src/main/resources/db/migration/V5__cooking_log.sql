-- The cooking log. A recipe counts as made once it has a cook event; there is no separate flag.
-- household_id is copied from the recipe so every lookup can filter on the session's household directly.
create table cook_event (
    id             uuid primary key,
    household_id   uuid not null references household (id) on delete cascade,
    recipe_id      uuid not null references recipe (id) on delete cascade,
    cooked_on      date not null,
    servings       integer check (servings between 1 and 100),
    make_again     text check (make_again in ('not_again', 'good', 'favourite')),
    next_time_note text,
    created_at     timestamptz not null default now()
);

create index cook_event_recipe on cook_event (recipe_id, cooked_on desc, created_at desc);

-- Photos of dishes (milestone 5) and of recipe pages (kind 'source', milestone 10). The image itself is
-- in the photo store under storage_key, re-encoded by the server so it carries no location data.
create table photo (
    id            uuid primary key,
    household_id  uuid not null references household (id) on delete cascade,
    recipe_id     uuid not null references recipe (id) on delete cascade,
    cook_event_id uuid references cook_event (id) on delete cascade,
    kind          text not null check (kind in ('dish', 'source')),
    storage_key   text not null unique,
    width         integer not null,
    height        integer not null,
    created_at    timestamptz not null default now(),
    check (kind <> 'dish' or cook_event_id is not null)
);

create index photo_recipe on photo (recipe_id, created_at desc);
create index photo_cook_event on photo (cook_event_id);

-- A cover the user picked. When empty, the newest dish photo is the cover.
alter table recipe add column cover_photo_id uuid references photo (id) on delete set null;
