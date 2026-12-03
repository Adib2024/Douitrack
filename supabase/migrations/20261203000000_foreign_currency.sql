-- Foreign-currency card payments: amount stays in MYR; the original is kept for reference.
alter table txns add column if not exists currency text not null default 'MYR';
alter table txns add column if not exists foreign_amount numeric(12,2);
