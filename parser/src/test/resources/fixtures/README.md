# Notification fixtures

One block per notification, blocks separated by a line containing only `---`.
Lines starting with `#` are comments. `text:` may span several lines — every line
after `text:` until the next `key:` is appended.

Keys:
- `package`  (required) notification package name
- `title`    optional
- `text`     required
- `time`     optional, `yyyy-MM-dd HH:mm` Malaysia time (default 2026-11-30 12:00)
- `expect`   `expense` | `skipped` | `sensitive` | `ignored`
- `amount`, `merchant`, `category`, `source` — checked when present (expense only)

To add a real sample: copy it from the app's Debug screen (Copy button), paste it
here, fill in what you expect, commit. CI fails if the parser disagrees.
Mask card numbers / account numbers / names before committing.
