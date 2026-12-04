-- Payments the user deleted. ingest-txn ignores these ids, so a notification that is
-- read again (still in the tray, listener reconnects) can't bring a deleted payment back.
create table if not exists deleted_txns (
  user_id uuid not null references users(id) on delete cascade,
  id text not null,
  deleted_at timestamptz not null default now(),
  primary key (user_id, id)
);
alter table deleted_txns enable row level security;
revoke all on deleted_txns from anon, authenticated;
