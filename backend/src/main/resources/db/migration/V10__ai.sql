-- Milestone 11: AI ideas, and Claude as the photo reader in place of the on-server one.

-- Every AI call, with what it cost. The monthly limit adds up cost_usd across all households.
create table ai_call (
    id                 uuid primary key,
    household_id       uuid not null references household (id) on delete cascade,
    purpose            text not null check (purpose in ('swaps', 'places', 'photo')),
    model              text,
    input_tokens       bigint not null,
    output_tokens      bigint not null,
    cache_write_tokens bigint not null,
    cache_read_tokens  bigint not null,
    searches           bigint not null,
    cost_usd           numeric(12, 6) not null,
    status             text not null check (status in ('ok', 'refused', 'bad_output', 'failed')),
    created_at         timestamptz not null
);

create index ai_call_created on ai_call (created_at);

-- The last time a household asked about an ingredient, reused for 90 days. Swaps go into substitution as
-- unconfirmed AI swaps; answer holds the places found, with their sources.
create table ai_answer (
    household_id  uuid not null references household (id) on delete cascade,
    ingredient_id uuid not null references ingredient (id) on delete cascade,
    kind          text not null check (kind in ('swaps', 'places')),
    answer        jsonb,
    created_at    timestamptz not null,
    primary key (household_id, ingredient_id, kind)
);

-- The on-server reader's results, kept so a second reading was quick. Claude reads each time instead.
alter table import_draft drop column ocr;
