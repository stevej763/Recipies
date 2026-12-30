-- Milestone 7: where things are bought, pins, other names for ingredients, the built-in guide and swaps.
-- The guide's entries are loaded from ingredient-guide.json by IngredientGuideMigration, which runs after
-- this and again whenever that file changes.

-- Other names for an ingredient, such as "scallions" for spring onions. A row with no household is built in.
create table ingredient_alias (
    id            uuid primary key,
    ingredient_id uuid not null references ingredient (id) on delete cascade,
    household_id  uuid references household (id) on delete cascade,
    alias         text not null
);

create unique index ingredient_alias_unique on ingredient_alias (household_id, lower(alias)) nulls not distinct;
create index ingredient_alias_ingredient on ingredient_alias (ingredient_id);

-- One row each time something was bought. Ticking an item records one; unticking deletes it. Clearing the
-- item keeps the purchase, so shopping_item_id goes back to null.
create table purchase (
    id               uuid primary key,
    household_id     uuid not null references household (id) on delete cascade,
    ingredient_id    uuid not null references ingredient (id) on delete cascade,
    shop_id          uuid not null references shop (id) on delete cascade,
    purchased_at     timestamptz not null,
    shopping_item_id uuid unique references shopping_item (id) on delete set null
);

create index purchase_ingredient on purchase (household_id, ingredient_id, purchased_at desc);

-- A shop the household always wants an ingredient under.
create table shop_pin (
    household_id  uuid not null references household (id) on delete cascade,
    ingredient_id uuid not null references ingredient (id) on delete cascade,
    shop_id       uuid not null references shop (id) on delete cascade,
    primary key (household_id, ingredient_id)
);

-- The built-in guide to hard-to-find ingredients. reviewed_on stays empty until a person has checked it.
create table ingredient_guide (
    ingredient_id uuid primary key references ingredient (id) on delete cascade,
    description   text not null,
    aisle_hint    text,
    reviewed_on   date
);

-- Chains that commonly stock it, and where in the shop. Never live stock.
create table ingredient_guide_shop (
    ingredient_id uuid not null references ingredient (id) on delete cascade,
    shop_id       uuid not null references shop (id) on delete cascade,
    position      integer not null,
    where_text    text,
    primary key (ingredient_id, shop_id)
);

-- Swaps for an ingredient. One swap can use several things, such as chilli flakes, soy and honey, so what it
-- uses is in substitution_part. A row with no household is built in.
create table substitution (
    id            uuid primary key,
    household_id  uuid references household (id) on delete cascade,
    ingredient_id uuid not null references ingredient (id) on delete cascade,
    name          text not null,
    ratio_text    text not null,
    effect        text,
    allergen_note text,
    origin        text not null check (origin in ('built_in', 'ai', 'user')),
    position      integer,
    created_at    timestamptz not null default now()
);

create unique index substitution_name_unique on substitution (household_id, ingredient_id, lower(name)) nulls not distinct;

-- factor: how much of this to buy for each unit of the original, in the original's unit, such as 0.5 for
-- "use half as much". Empty when the units differ, and then the list shows no amount.
create table substitution_part (
    substitution_id uuid not null references substitution (id) on delete cascade,
    position        integer not null,
    ingredient_id   uuid not null references ingredient (id) on delete cascade,
    factor          numeric(12, 4),
    primary key (substitution_id, position)
);

create index substitution_part_ingredient on substitution_part (ingredient_id);

create table substitution_verdict (
    household_id    uuid not null references household (id) on delete cascade,
    substitution_id uuid not null references substitution (id) on delete cascade,
    worked          boolean not null,
    primary key (household_id, substitution_id)
);

-- "Use this instead" for the next cook of one recipe. It changes the list, and ends when that cook is logged.
create table active_swap (
    household_id    uuid not null references household (id) on delete cascade,
    recipe_id       uuid not null references recipe (id) on delete cascade,
    ingredient_id   uuid not null references ingredient (id) on delete cascade,
    substitution_id uuid not null references substitution (id) on delete cascade,
    primary key (recipe_id, ingredient_id)
);

-- The swaps a cook used, so the user can say afterwards whether they worked.
create table cook_swap (
    cook_event_id   uuid not null references cook_event (id) on delete cascade,
    ingredient_id   uuid not null references ingredient (id) on delete cascade,
    substitution_id uuid not null references substitution (id) on delete cascade,
    primary key (cook_event_id, ingredient_id)
);

-- Search links, each opened by hand on 30 December 2026 and seen to show results for the word searched.
-- Tesco, Sainsbury’s, Asda, Aldi, Waitrose and Co-op refused or didn’t answer, so theirs stay empty until
-- someone opens them in a browser.
update shop set search_url_template = case name
    when 'Morrisons' then 'https://groceries.morrisons.com/search?q={query}'
    when 'Lidl' then 'https://www.lidl.co.uk/q/search?q={query}'
    when 'Iceland' then 'https://www.iceland.co.uk/search?q={query}'
    when 'Ocado' then 'https://www.ocado.com/search?q={query}'
    when 'M&S' then 'https://www.marksandspencer.com/food/search?searchTerm={query}'
end
where household_id is null and name in ('Morrisons', 'Lidl', 'Iceland', 'Ocado', 'M&S');
