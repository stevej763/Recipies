-- A recipe imported from a link keeps the picture on its page as a 'web' photo. Like a 'source' photo
-- it belongs to no cook, and either is the cover until the recipe has a dish photo. A link draft holds
-- the picture in photo_id and photo_key until it is saved, discarded or 7 days old.
alter table photo drop constraint photo_kind_check;
alter table photo add constraint photo_kind_check check (kind in ('dish', 'source', 'web'));
