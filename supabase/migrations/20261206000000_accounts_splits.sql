-- Accounts: a balance you enter now and then; payments from matching sources adjust it in between.
create table if not exists accounts (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references users(id) on delete cascade,
  name text not null,
  kind text not null check (kind in ('bank','ewallet','card','cash')),
  balance numeric(12,2) not null default 0,      -- for a card: amount owed
  balance_at timestamptz not null default now(), -- payments after this adjust the balance
  sources text[] not null default '{}',           -- txn sources that belong here, e.g. {MAE,MAE QR,MAE Transfer}
  card_limit numeric(12,2),
  due_day int check (due_day between 1 and 31),
  color text,
  sort int not null default 0,
  created_at timestamptz not null default now()
);
-- Split bills: one payment shared with others; only your share counts toward your budget.
create table if not exists splits (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references users(id) on delete cascade,
  txn_id text not null,
  title text not null,
  total numeric(12,2) not null,
  my_share numeric(12,2) not null,
  created_at timestamptz not null default now(),
  unique (user_id, txn_id)
);
create table if not exists split_people (
  id uuid primary key default gen_random_uuid(),
  split_id uuid not null references splits(id) on delete cascade,
  name text not null,
  share numeric(12,2) not null,
  paid boolean not null default false,
  paid_txn text,
  paid_at timestamptz
);
alter table txns add column if not exists full_amount numeric(12,2);  -- original amount when split
alter table accounts enable row level security;
alter table splits enable row level security;
alter table split_people enable row level security;
revoke all on accounts, splits, split_people from anon, authenticated;
