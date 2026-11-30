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
