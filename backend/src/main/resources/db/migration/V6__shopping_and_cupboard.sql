-- Milestone 6: shops, the cupboard and the shopping list. Purchases and shop learning come in milestone 7.

-- Shops. A row with no household is one of the big UK chains, built in and read-only; a household's own
-- rows are local shops it added. search_url_template stays empty until each link is checked by hand.
create table shop (
    id                  uuid primary key,
    household_id        uuid references household (id) on delete cascade,
    name                text not null,
    kind                text not null check (kind in ('chain', 'local')),
    search_url_template text
);

create unique index shop_name_unique on shop (household_id, lower(name)) nulls not distinct;

insert into shop (id, household_id, name, kind) values
    (gen_random_uuid(), null, 'Tesco', 'chain'),
    (gen_random_uuid(), null, 'Sainsbury’s', 'chain'),
    (gen_random_uuid(), null, 'Asda', 'chain'),
    (gen_random_uuid(), null, 'Morrisons', 'chain'),
    (gen_random_uuid(), null, 'Waitrose', 'chain'),
    (gen_random_uuid(), null, 'Aldi', 'chain'),
    (gen_random_uuid(), null, 'Lidl', 'chain'),
    (gen_random_uuid(), null, 'M&S', 'chain'),
    (gen_random_uuid(), null, 'Co-op', 'chain'),
    (gen_random_uuid(), null, 'Iceland', 'chain'),
    (gen_random_uuid(), null, 'Ocado', 'chain');

-- The shops a household uses, in its order (main shop first). Removing one disables it, so items and,
-- later, purchases that name it keep their shop.
create table household_shop (
    household_id uuid not null references household (id) on delete cascade,
    shop_id      uuid not null references shop (id) on delete cascade,
    enabled      boolean not null default true,
    position     integer not null,
    primary key (household_id, shop_id)
);

-- Built-in ingredients that keep, so Finish shop can put them in the cupboard. A household can change
-- the flag for itself in ingredient_setting. The guide adds more built-in ingredients in milestone 7.
insert into ingredient (id, household_id, name, keeps)
select gen_random_uuid(), null, name, true
from unnest(array[
    'salt', 'sea salt', 'black pepper', 'black peppercorns', 'sugar', 'caster sugar', 'granulated sugar',
    'light brown sugar', 'dark brown sugar', 'icing sugar', 'plain flour', 'self-raising flour',
    'strong white bread flour', 'cornflour', 'baking powder', 'bicarbonate of soda', 'dried yeast',
    'olive oil', 'extra virgin olive oil', 'vegetable oil', 'sunflower oil', 'rapeseed oil', 'sesame oil',
    'soy sauce', 'light soy sauce', 'dark soy sauce', 'fish sauce', 'Worcestershire sauce', 'tomato purée',
    'tomato ketchup', 'mayonnaise', 'Dijon mustard', 'wholegrain mustard', 'English mustard', 'honey',
    'maple syrup', 'golden syrup', 'white wine vinegar', 'red wine vinegar', 'balsamic vinegar',
    'cider vinegar', 'rice vinegar', 'rice', 'basmati rice', 'long grain rice', 'jasmine rice', 'risotto rice',
    'pasta', 'spaghetti', 'penne', 'rigatoni', 'fusilli', 'linguine', 'lasagne sheets', 'egg noodles',
    'rice noodles', 'couscous', 'bulgur wheat', 'quinoa', 'porridge oats', 'red lentils', 'chopped tomatoes',
    'plum tomatoes', 'passata', 'coconut milk', 'chickpeas', 'kidney beans', 'black beans', 'butter beans',
    'cannellini beans', 'baked beans', 'stock cubes', 'chicken stock cubes', 'vegetable stock cubes',
    'beef stock cubes', 'curry powder', 'medium curry powder', 'garam masala', 'ground cumin', 'cumin seeds',
    'ground coriander', 'ground turmeric', 'turmeric', 'smoked paprika', 'paprika', 'chilli flakes',
    'chilli powder', 'cayenne pepper', 'ground cinnamon', 'ground ginger', 'ground nutmeg', 'dried oregano',
    'dried thyme', 'mixed herbs', 'bay leaves', 'vanilla extract', 'frozen peas', 'peanut butter',
    'sesame seeds', 'cocoa powder', 'butter'
]) as seed(name);

-- Recipes saved before this point linked their lines to the household's own copy of these names.
-- Point them at the built-in ingredient instead, and drop the copies, so the list and cupboard see one.
update recipe_ingredient ri set ingredient_id = b.id
from ingredient h join ingredient b on b.household_id is null and lower(b.name) = lower(h.name)
where ri.ingredient_id = h.id and h.household_id is not null;

delete from ingredient h
using ingredient b
where h.household_id is not null and b.household_id is null and lower(b.name) = lower(h.name);

create table ingredient_setting (
    household_id  uuid not null references household (id) on delete cascade,
    ingredient_id uuid not null references ingredient (id) on delete cascade,
    keeps         boolean not null,
    primary key (household_id, ingredient_id)
);

create table cupboard_item (
    household_id  uuid not null references household (id) on delete cascade,
    ingredient_id uuid not null references ingredient (id) on delete cascade,
    always_have   boolean not null default false,
    created_at    timestamptz not null default now(),
    primary key (household_id, ingredient_id)
);

-- One active list per household, created the first time it is needed.
create table shopping_list (
    id           uuid primary key,
    household_id uuid not null references household (id) on delete cascade,
    status       text not null default 'active' check (status in ('active', 'done')),
    created_at   timestamptz not null default now()
);

create unique index shopping_list_one_active on shopping_list (household_id) where status = 'active';

-- One row per ingredient on the list. Items typed by hand that name the same ingredient join its row;
-- a recipe line that couldn't be read has no ingredient and stays on a row of its own.
create table shopping_item (
    id            uuid primary key,
    list_id       uuid not null references shopping_list (id) on delete cascade,
    ingredient_id uuid references ingredient (id),
    name          text not null,
    shop_id       uuid references shop (id) on delete set null,
    shop_source   text check (shop_source in ('chosen', 'learned', 'pinned')),
    checked_at    timestamptz,
    version       bigint not null default 0,
    created_at    timestamptz not null default now()
);

create unique index shopping_item_ingredient on shopping_item (list_id, ingredient_id);
create index shopping_item_list on shopping_item (list_id, created_at);

-- Each time a recipe is added is a batch, so removing it takes away only its share.
create table shopping_batch (
    id         uuid primary key,
    list_id    uuid not null references shopping_list (id) on delete cascade,
    recipe_id  uuid not null references recipe (id) on delete cascade,
    servings   integer,
    factor     numeric(12, 6) not null default 1,
    created_at timestamptz not null default now()
);

create index shopping_batch_list on shopping_batch (list_id, created_at);

-- One recipe line's share of an item, already scaled, or an amount typed by hand (no batch).
create table shopping_item_amount (
    id         uuid primary key,
    item_id    uuid not null references shopping_item (id) on delete cascade,
    batch_id   uuid references shopping_batch (id) on delete cascade,
    recipe_id  uuid references recipe (id) on delete cascade,
    line_id    uuid,
    quantity   numeric(12, 4),
    unit       text,
    created_at timestamptz not null default now()
);

create index shopping_item_amount_item on shopping_item_amount (item_id);
create index shopping_item_amount_batch on shopping_item_amount (batch_id);
