-- Ingredients. A row with no household is built in and read-only (the guide arrives in milestone 7);
-- the rest belong to one household and are created the first time a recipe or list names them.
create table ingredient (
    id           uuid primary key,
    household_id uuid references household (id) on delete cascade,
    name         text not null,
    aisle        text,
    keeps        boolean not null default false,
    created_at   timestamptz not null default now()
);

create unique index ingredient_name_unique on ingredient (household_id, lower(name)) nulls not distinct;

create table recipe (
    id           uuid primary key,
    household_id uuid not null references household (id) on delete cascade,
    title        text not null,
    description  text,
    source_url   text,
    servings     integer check (servings between 1 and 100),
    prep_minutes integer check (prep_minutes >= 0),
    cook_minutes integer check (cook_minutes >= 0),
    archived_at  timestamptz,
    version      bigint not null default 0,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);

create index recipe_household on recipe (household_id, created_at desc);

-- Each line keeps raw_text exactly as typed, beside what was read from it. A line that couldn't be read
-- has needs_check set and no parsed parts. name is the ingredient as written in this line, e.g.
-- "chicken thighs"; ingredient_id links it to the household's ingredient for the list and cupboard.
create table recipe_ingredient (
    id            uuid primary key,
    recipe_id     uuid not null references recipe (id) on delete cascade,
    position      integer not null,
    section       text,
    raw_text      text not null,
    ingredient_id uuid references ingredient (id),
    name          text,
    quantity      numeric(12, 4),
    quantity_max  numeric(12, 4),
    unit          text,
    preparation   text,
    optional      boolean not null default false,
    needs_check   boolean not null default false
);

create index recipe_ingredient_recipe on recipe_ingredient (recipe_id, position);
create index recipe_ingredient_ingredient on recipe_ingredient (ingredient_id);

create table recipe_step (
    id        uuid primary key,
    recipe_id uuid not null references recipe (id) on delete cascade,
    position  integer not null,
    text      text not null
);

create index recipe_step_recipe on recipe_step (recipe_id, position);

create table tag (
    id           uuid primary key,
    household_id uuid not null references household (id) on delete cascade,
    name         text not null
);

create unique index tag_name_unique on tag (household_id, lower(name));

create table recipe_tag (
    recipe_id uuid not null references recipe (id) on delete cascade,
    tag_id    uuid not null references tag (id) on delete cascade,
    primary key (recipe_id, tag_id)
);

create index recipe_tag_tag on recipe_tag (tag_id);
