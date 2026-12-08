# Douitrack — notes for Claude

## Commits
- Commit as the repo owner, with Claude as co-author:
  `git config user.name "Muhammad Adib"` and
  `git config user.email "122847193+Adib2024@users.noreply.github.com"` (GitHub noreply — never a personal email; the repo is public).
- Keep the `Co-Authored-By: Claude ...` trailer.

## Build & release
- No local Android SDK on the owner's PC; GitHub Actions builds everything.
- Push to `main` → parser tests → signed APK → GitHub Release `v<run_number>`; the app's in-app updater picks it up.
- Run `./gradlew :parser:test` before pushing parser changes.

## Parser fixtures
- Real notification samples go in `parser/src/test/resources/fixtures/` (format in its README).
- Mask names, card and account numbers before committing — the repo is public.

## Backend
- Supabase project `bttqkzjdammvamwacnfy` (ap-southeast-1). Edge Functions in `supabase/functions/`;
  the app talks only to them with the `INGEST_TOKEN` bearer, never to tables directly.

## Pending: Play-ready auth migration (planned)
- Snapshots of all public tables: `backup_20261204` and the newer `backup_20261208` (use this one; no API access,
  anon/authenticated revoked).
  The owner is the `users` row with `is_owner = true`. After the new sign-in ships, restore the owner's rows from it
  by remapping `user_id` to the owner's new auth user id. Drop the schema only after the owner confirms the restore.
- Decisions: Google sign-in + email OTP, open sign-up, everyone starts fresh (owner data restored from backup),
  privacy/deletion page on GitHub Pages. Parked: Play-only build without updater, Play console/testing, Supabase Pro.
