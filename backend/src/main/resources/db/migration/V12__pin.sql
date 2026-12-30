-- One household, unlocked with a PIN (30 December 2026). Email and password accounts are gone: reading is
-- open to anyone, and changes need a session unlocked with the household's PIN.

drop table household_member;
drop table app_user;
drop extension if exists citext;

-- Keep the oldest household; any others, and everything they own, go. Recipe lines and list items point at
-- ingredients without cascading, so their recipes and lists go first.
create temporary table kept_household on commit drop as
select id from household order by created_at, id limit 1;
delete from recipe where household_id not in (select id from kept_household);
delete from shopping_list where household_id not in (select id from kept_household);
delete from household where id not in (select id from kept_household);

-- Null until someone chooses a PIN on first use. A bcrypt hash, as the passwords were.
alter table household add column pin_hash text;

-- There is only ever one household.
create unique index household_only_one on household ((true));

insert into household (id, name)
select gen_random_uuid(), 'Home'
where not exists (select 1 from household);

-- Old sessions belonged to accounts that no longer exist.
delete from spring_session;
