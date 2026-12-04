-- Per-user budget lines (custom names/order), per-user category -> line mapping, custom categories, income.
alter table budgets add column if not exists sort int not null default 0;
update budgets set sort = case line
  when 'Makan' then 1 when 'Minyak & tol' then 2 when 'Bil & langganan' then 3
  when 'Lain-lain' then 4 when 'Kereta & kesihatan' then 5 else 9 end
where sort = 0;

alter table users add column if not exists monthly_income numeric(12,2);

-- Which line each category counts toward, per user (null line = tracked, not counted).
-- Also holds custom categories (is_custom = true).
create table if not exists user_categories (
  user_id uuid not null references users(id) on delete cascade,
  category text not null,
  line text,
  is_custom boolean not null default false,
  primary key (user_id, category)
);
alter table user_categories enable row level security;
revoke all on user_categories from anon, authenticated;

insert into categories (category, line) values ('Income', null) on conflict (category) do nothing;

insert into user_categories (user_id, category, line)
  select u.id, c.category, c.line from users u cross join categories c
on conflict do nothing;

-- New users also get the default mapping.
create or replace function add_user(p_name text, p_token_hash text) returns uuid
language plpgsql security definer set search_path = public as $$
declare uid uuid;
begin
  insert into users (name, token_hash) values (p_name, p_token_hash) returning id into uid;
  insert into budgets (user_id, line, monthly, sort) values
    (uid, 'Makan', 600, 1), (uid, 'Minyak & tol', 200, 2), (uid, 'Bil & langganan', 120, 3),
    (uid, 'Lain-lain', 300, 4), (uid, 'Kereta & kesihatan', 450, 5);
  insert into user_categories (user_id, category, line) select uid, category, line from categories;
  insert into category_rules (user_id, keyword, category)
    select uid, keyword, category from category_rules where user_id = (select id from users where is_owner);
  return uid;
end $$;
revoke all on function add_user(text, text) from public, anon, authenticated;

-- Replace a user's whole budget setup atomically (called by the `budget` Edge Function).
create or replace function save_budget(p_user uuid, p_income numeric, p_lines jsonb, p_categories jsonb)
returns void language plpgsql security definer set search_path = public as $$
begin
  update users set monthly_income = p_income where id = p_user;
  delete from budgets where user_id = p_user;
  insert into budgets (user_id, line, monthly, sort)
    select p_user, l->>'line', (l->>'monthly')::numeric, coalesce((l->>'sort')::int, 0)
    from jsonb_array_elements(p_lines) l;
  delete from user_categories where user_id = p_user;
  insert into user_categories (user_id, category, line, is_custom)
    select p_user, c->>'category', nullif(c->>'line', ''), coalesce((c->>'custom')::boolean, false)
    from jsonb_array_elements(p_categories) c;
end $$;
revoke all on function save_budget(uuid, numeric, jsonb, jsonb) from public, anon, authenticated;
