-- Instalments: a payment split into monthly parts (one txn row per part, dated in its month).
alter table txns add column if not exists plan_id text;
alter table txns add column if not exists part int;
alter table txns add column if not exists parts int;
alter table txns add column if not exists plan_total numeric(12,2);
create index if not exists txns_plan_idx on txns (user_id, plan_id) where plan_id is not null;

-- Savings goals. saved = money added by hand; auto_tabung adds MAE Tabung top-ups since the goal was made.
create table if not exists goals (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references users(id) on delete cascade,
  name text not null,
  target numeric(12,2) not null check (target > 0),
  saved numeric(12,2) not null default 0,
  target_date date,
  icon text,
  auto_tabung boolean not null default false,
  created_at timestamptz not null default now()
);
-- Things you own, for cost-per-day.
create table if not exists items (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references users(id) on delete cascade,
  name text not null,
  price numeric(12,2) not null check (price >= 0),
  bought_on date not null,
  icon text,
  created_at timestamptz not null default now()
);
alter table goals enable row level security;
alter table items enable row level security;
revoke all on goals, items from anon, authenticated;
