-- Milestone 8: changes to the shopping list made with poor signal and sent later. Each change has an id made
-- on the phone; a row here means it has been applied, so sending it again does nothing. Ids are kept per
-- household, so one household can't block another's change by sending its id first.
create table list_change (
    household_id   uuid not null references household (id) on delete cascade,
    change_id      uuid not null,
    applied_at     timestamptz not null default now(),
    -- For an item added on the phone: the phone's id for it, the row it went on (the same id, unless it joined
    -- a row already there or the id was taken) and the amount it added, so later changes on the phone find it.
    client_item_id uuid,
    item_id        uuid,
    amount_id      uuid,
    primary key (household_id, change_id)
);

create index list_change_client_item on list_change (household_id, client_item_id) where client_item_id is not null;
