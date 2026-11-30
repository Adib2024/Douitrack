# Douitrack

Automatic expense tracker for Android (Malaysia, RM). Reads bank/payment notifications
(MAE, Maybank, PB engage, Setel), extracts each expense, categorises it, and uploads to Supabase.

## Install / update
Open **Releases** on your phone → latest `douitrack-vN.apk` → install. Every build is signed
with the same key, so new versions install over old ones.

## How it works
```
notification ──► TxnListenerService ──► :parser (pure Kotlin) ──► Room local_txn (queue + dedupe)
                     │  whitelist only         │ OTP/TAC/PIN dropped        │
                     ▼                         ▼                            ▼ WorkManager (retries offline)
                 raw_log (Debug screen)   category rules              Edge Function ingest-txn ──► txns
```
- `parser/` — whitelist, secret filter, amount/merchant extraction, incoming-money skip, refunds (negative),
  own-transfer / card-payment detection (`Transfer - own`), category rules, dedupe id
  `sha256(package|amount|merchant|minute)`. Pure JVM, tested in CI.
- `parser/src/test/resources/fixtures/` — notification samples. **Add real ones** (Debug → Copy) and CI checks them.
- `app/` — Compose UI (Home, Add, Debug, Settings), listener, Room, WorkManager.
- `supabase/` — schema migration + Edge Functions `ingest-txn`, `update-txn`, `summary`.

## Security
- Only whitelisted packages are read. Anything matching OTP/TAC/kod/code/PIN/password is dropped before storage.
- The APK contains no Supabase key — only the Edge Function URL. A personal token (EncryptedSharedPreferences)
  is checked by the functions, which use the service role server-side. RLS on, no policies → no anon access.

## Supabase
Project ref `bttqkzjdammvamwacnfy` (ap-southeast-1). Secret `INGEST_TOKEN` is set in
Dashboard → Edge Functions → Secrets. Redeploy functions:
```
npx supabase functions deploy --project-ref bttqkzjdammvamwacnfy
```

## CI (GitHub Actions)
Every push: parser tests → signed release APK (artifact). Push to `main` also publishes Release `v<run_number>`.
Secrets: `KEYSTORE_B64` (base64 of the release keystore, alias `douitrack`) and `KEYSTORE_PASS`
(store + key password). Without them the APK is debug-signed and no Release is made.

## Budget lines
| Line | Monthly | Categories |
|---|---|---|
| Makan | 600 | Food - Meals, Food - Coffee, Groceries |
| Minyak & tol | 200 | Fuel, Toll, Parking |
| Bil & langganan | 120 | Subs, Bills |
| Lain-lain | 300 | Shopping, Misc, Unverified - check |
| Kereta & kesihatan | 450 | Car, Medical & personal care |
| (not counted) | – | Travel, Rent, Transfer - own, Investment |
