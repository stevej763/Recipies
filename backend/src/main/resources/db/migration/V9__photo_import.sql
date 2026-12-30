-- A photo draft keeps its photo in the photo store, under photo_key, until it is saved, discarded or
-- 7 days old. On save it becomes the recipe's source photo, with the same id and files.
alter table import_draft add column photo_id uuid;
alter table import_draft add column photo_width integer;
alter table import_draft add column photo_height integer;
-- What text recognition found, so reading again with other boxes doesn't run it again.
alter table import_draft add column ocr jsonb;
alter table import_draft add check (kind <> 'photo' or (photo_id is not null and photo_key is not null));
