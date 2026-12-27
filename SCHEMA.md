# SCHEMA.md — the real database contract (v2, 26 Nov 2026)

The database is **not** designed on paper any more: it is this file plus
`app/src/main/java/com/zzu/unblock/data/UnblockDbHelper.kt`. If the two ever disagree, the code
wins — but do not let them disagree, edit both in the same commit.

> Siam wrote a `schema_v1.md` on D0 with different column names (`package`, `status`,
> `notif_key` with `_id`, `NotificationStore`, `CaptureHooks`). Three of its ideas were good and
> are now in v2. The renames are **rejected**: four branches compile against the current names,
> and renaming columns a week before the demo buys nothing. Everything else in his document is
> superseded by this file.

## Tables

### notification_event — written by the collector (M1), read by digest (M3) and stats (M5)

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | autoincrement |
| `package_name` | TEXT NOT NULL | `com.tencent.mm` |
| `app_label` | TEXT | `WeChat` — resolved once by the collector |
| `title` | TEXT | sender name / notification title |
| `body` | TEXT | text, capped at 200 characters |
| `posted_at` | INTEGER NOT NULL | epoch millis, from the notification itself |
| `is_urgent` | INTEGER | 1 when the engine let it through |
| `is_held` | INTEGER | 1 when it was held (the inverse of `is_urgent`) |
| `session_id` | INTEGER NOT NULL | `-1` when no session was running |
| `reason` | TEXT | **v2** — why the engine decided, e.g. `keyword: due tonight` |
| `opened_at` | INTEGER NOT NULL | **v3** — when the user opened it in the digest, 0 = never |
| `dismissed` | INTEGER NOT NULL | **v3** — hidden from every screen, still counted by Suggestions for seven days |
| `notif_key` | TEXT | **v2** — the original StatusBarNotification key, for cancel/replace |

`is_held` and `is_urgent` are kept instead of Siam's single `status` column because the engine,
the tests, the digest and the stats all read them today; a second representation would be one
more thing to keep in sync. The `reason` column carries the information his `status` idea was
really after.

### focus_session — written by the focus service (M2), read by stats (M5)

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | autoincrement |
| `started_at` | INTEGER NOT NULL | epoch millis |
| `ended_at` | INTEGER | NULL while the session is still running |
| `planned_minutes` | INTEGER NOT NULL | **v2** — 15 / 25 / 45, as chosen by the user |
| `held_count` | INTEGER NOT NULL | written when the session closes |
| `passed_count` | INTEGER NOT NULL | written when the session closes |

### rule — written by the rules screen (M6), read by the engine (M4)

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK | autoincrement |
| `type` | TEXT NOT NULL | `allowed_app` · `keyword` · `quiet_hours` · `person_pass` · `person_wait` · `knock` · `crowd_off` · `suggest_no` |
| `value` | TEXT | package name, a word, `22:00-07:00`, a sender's name, or `on` |
| `enabled` | INTEGER NOT NULL | 1 = active, so a rule can be switched off without deleting it |

**`UNIQUE(type, value)`** since v2: adding the same rule twice is ignored instead of duplicating.
`addRule` inserts with `CONFLICT_IGNORE`, so the rules screen does not need its own guard.

## Kotlin API — `UnblockDbHelper`

| Method | Used by |
|---|---|
| `insertNotification(n): Long` | M1 collector |
| `notificationsForSession(id)` | M3 digest, M2 session summary |
| `notificationsBetween(from, to)` | M3 "Today" filter, M5 stats |
| `recentFromSender(title, since)` | M4 repeat-sender rule |
| `dismissNotification(id)` / `markOpened(id)` / `history()` | M3 dismiss and open; Suggestions, Promises, RulePreview |
| `countHeld(since)` / `countPassed(since)` | M2 ongoing notification, M5 totals |
| `topApps(since, limit)` | M5 "noisiest app" |
| `startSession(startedAt, plannedMinutes)` | M2 |
| `endSession(id, endedAt, held, passed)` | M2 |
| `recentSessions(limit)` | M5 |
| `addRule(type, value)` / `rules(type)` / `removeRule(type, value)` | M6, M4 |

## Migration policy

`DB_VERSION = 3`. `onUpgrade` performs additive `ALTER TABLE` statements, so a phone that already
holds data keeps it. Verified on the emulator by installing v2 over a v1 database: old rows survive
with `reason`/`notif_key` = NULL, new rows are written with both columns filled.

Rules for everyone, from now until 3 December:

1. **Additive only** — new columns, new methods. No renames, no type changes.
2. Every change bumps `DB_VERSION` and adds its `ALTER TABLE` in the same commit.
3. A column that another module reads is announced in the group before the commit.
4. `./gradlew :app:assembleDebug :app:testDebugUnitTest` must be green when you push.
