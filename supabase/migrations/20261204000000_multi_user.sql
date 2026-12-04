-- Multi-user: each person has their own txns, rules and budgets.
-- The original owner keeps using the INGEST_TOKEN secret; others use a personal token (stored only as a SHA-256 hash).
create table if not exists users (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  token_hash text unique,
  is_owner boolean not null default false,
  created_at timestamptz default now()
);
alter table users enable row level security;
revoke all on users from anon, authenticated;
insert into users (name, is_owner) select 'Adib', true where not exists (select 1 from users where is_owner);

-- categories -> budgets FK must go before budgets' key changes (category->line mapping stays global)
alter table categories drop constraint if exists categories_line_fkey;

-- txns
alter table txns add column if not exists user_id uuid references users(id) on delete cascade;
update txns set user_id = (select id from users where is_owner) where user_id is null;
alter table txns alter column user_id set not null;
alter table txns drop constraint if exists txns_pkey;
alter table txns add primary key (user_id, id);
create index if not exists txns_user_date_idx on txns (user_id, date desc);

-- category_rules
alter table category_rules add column if not exists user_id uuid references users(id) on delete cascade;
update category_rules set user_id = (select id from users where is_owner) where user_id is null;
alter table category_rules alter column user_id set not null;
alter table category_rules drop constraint if exists category_rules_pkey;
alter table category_rules add primary key (user_id, keyword);

-- budgets
alter table budgets add column if not exists user_id uuid references users(id) on delete cascade;
update budgets set user_id = (select id from users where is_owner) where user_id is null;
alter table budgets alter column user_id set not null;
alter table budgets drop constraint if exists budgets_pkey;
alter table budgets add primary key (user_id, line);

-- New user: default budgets + a copy of the starter rules.
create or replace function add_user(p_name text, p_token_hash text) returns uuid
language plpgsql security definer set search_path = public as $$
declare uid uuid;
begin
  insert into users (name, token_hash) values (p_name, p_token_hash) returning id into uid;
  insert into budgets (user_id, line, monthly) values
    (uid, 'Makan', 600), (uid, 'Minyak & tol', 200), (uid, 'Bil & langganan', 120),
    (uid, 'Lain-lain', 300), (uid, 'Kereta & kesihatan', 450);
  insert into category_rules (user_id, keyword, category)
    select uid, keyword, category from category_rules where user_id = (select id from users where is_owner);
  return uid;
end $$;
revoke all on function add_user(text, text) from public, anon, authenticated;
