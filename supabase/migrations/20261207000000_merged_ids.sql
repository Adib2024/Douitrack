-- Same purchase seen twice (e.g. Setel "paid using your bank card" + the card's own alert):
-- the kept row remembers the ids it absorbed so re-uploads don't come back.
alter table txns add column if not exists merged_ids text[] not null default '{}';
