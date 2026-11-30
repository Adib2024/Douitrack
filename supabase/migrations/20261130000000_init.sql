-- Douitrack initial schema
create table if not exists txns (
  id text primary key,
  date date not null,
  amount numeric(10,2) not null,
  merchant text,
  category text not null,
  source text,                  -- 'MAE QR','MAE Transfer','Maybank CC','PB CC','Setel','Cash'
  note text,
  origin text default 'notif',  -- 'notif' | 'manual' | 'import'
  raw text,
  created_at timestamptz default now()
);
create index if not exists txns_date_idx on txns (date desc);

create table if not exists category_rules (keyword text primary key, category text not null);
create table if not exists budgets (line text primary key, monthly numeric(10,2) not null);
-- category -> budget line; line null = out of budget (tracked, not counted)
create table if not exists categories (category text primary key, line text references budgets(line));

alter table txns enable row level security;
alter table category_rules enable row level security;
alter table budgets enable row level security;
alter table categories enable row level security;
-- No policies: anon/authenticated get nothing. Edge Functions use service role.
revoke all on txns, category_rules, budgets, categories from anon, authenticated;

insert into budgets (line, monthly) values
  ('Makan', 600), ('Minyak & tol', 200), ('Bil & langganan', 120),
  ('Lain-lain', 300), ('Kereta & kesihatan', 450)
on conflict (line) do update set monthly = excluded.monthly;

insert into categories (category, line) values
  ('Food - Meals','Makan'), ('Food - Coffee','Makan'), ('Groceries','Makan'),
  ('Fuel','Minyak & tol'), ('Toll','Minyak & tol'), ('Parking','Minyak & tol'),
  ('Subs','Bil & langganan'), ('Bills','Bil & langganan'),
  ('Shopping','Lain-lain'), ('Misc','Lain-lain'), ('Unverified - check','Lain-lain'),
  ('Car','Kereta & kesihatan'), ('Medical & personal care','Kereta & kesihatan'),
  ('Travel',null), ('Rent',null), ('Transfer - own',null), ('Investment',null)
on conflict (category) do update set line = excluded.line;

insert into category_rules (keyword, category) values
  ('otwc','Food - Meals'),('top global','Food - Meals'),('mcd','Food - Meals'),('mcdonald','Food - Meals'),
  ('kfc','Food - Meals'),('subway','Food - Meals'),('restoran','Food - Meals'),('nasi','Food - Meals'),
  ('ayam','Food - Meals'),('mamak','Food - Meals'),('kedai makan','Food - Meals'),
  ('cbtl','Food - Coffee'),('coffee bean','Food - Coffee'),('zus','Food - Coffee'),('starbucks','Food - Coffee'),
  ('tealive','Food - Coffee'),('kenangan','Food - Coffee'),
  ('mydin','Groceries'),('lotus','Groceries'),('giant','Groceries'),('jaya grocer','Groceries'),
  ('99 speedmart','Groceries'),('kk mart','Groceries'),('7-eleven','Groceries'),
  ('setel','Fuel'),('petronas','Fuel'),('shell','Fuel'),('petron','Fuel'),('bhpetrol','Fuel'),('caltex','Fuel'),
  ('plus','Toll'),('toll','Toll'),('tng reload','Toll'),
  ('parking','Parking'),('flexi','Parking'),
  ('claude','Subs'),('anthropic','Subs'),('google','Subs'),('netflix','Subs'),('spotify','Subs'),('youtube','Subs'),
  ('unifi','Bills'),('tm','Bills'),('celcom','Bills'),('maxis','Bills'),('digi','Bills'),('u mobile','Bills'),
  ('tnb','Bills'),('air selangor','Bills'),
  ('shopee','Shopping'),('lazada','Shopping'),('tiktok shop','Shopping'),('uniqlo','Shopping'),
  ('klinik','Medical & personal care'),('clinic','Medical & personal care'),('pharmacy','Medical & personal care'),
  ('farmasi','Medical & personal care'),('guardian','Medical & personal care'),('watsons','Medical & personal care'),
  ('barber','Medical & personal care'),
  ('proton','Car'),('workshop','Car'),('tayar','Car'),('tyre','Car'),('insurans','Car'),('jpj','Car'),
  ('asnb','Investment'),('asb','Investment'),('kwsp','Investment'),('public gold','Investment'),
  ('luno','Investment'),('moomoo','Investment')
on conflict (keyword) do nothing;
