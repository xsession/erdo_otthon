# Storage

## Web: SQLite in `DATA_DIR`

The database is `foresthome.sqlite3` (default `/data` in Docker, `web/data/` otherwise), opened in **WAL** mode with a 20 s busy timeout. Access goes through one `RLock`.

| Table | Purpose | Key |
| --- | --- | --- |
| `sources` | Name, URL, type, enabled flag, last sync time, status text | `id`; `url` unique |
| `listings` | One row per listing: full record as JSON in `data`, plus `source_id`, `first_seen`, `last_seen`, `saved`, `ignored` | `url` |
| `details` | Detail-page check: time, anonymous advertiser key, advertiser type, agency name, error | `url` |
| `photos` | Per photo: SHA-256, dHash, flags JSON, owning listing | `photo_url` |
| `geocode_cache` | Query JSON → latitude/longitude (NULL for a miss) with check time | `query` |

The listing's *content* lives in a JSON blob, so adding a derived field (for example `trust`) needs no migration. User state (`saved`, `ignored`) and `first_seen` are real columns because they must never be overwritten by a refresh.

## Upsert semantics

When a listing with a known URL is seen again (`Store.upsert`):

- `saved`, `ignored` and `first_seen` are **preserved**; `last_seen` is updated.
- New values are **merged over** the previous record, but only if non-null and non-empty. A later fetch that lacks a field cannot erase what an earlier one learned (for example an amenity from a detail page).
- `source_id` follows the latest source that saw it.

Consequences:

- Dismissing a listing (*Nem érdekel*) survives refreshes; restoring it is a flag flip.
- A listing that disappears from a portal is **not** deleted. There is no "expired" state — it simply stops updating `last_seen`. Verify liveness yourself.
- Removing a source deletes its listings (and, for a Facebook group, its imported posts).

!!! info "Result cap"
    `all_listings` returns the **1 000 most recently first-seen** rows, newest first; that is also what the UI receives.

## Android: SQLite `foresthome.db`

`Store` (a `SQLiteOpenHelper`, schema version 7) keeps listings as **columns** (price, area, rooms, forest, walk minutes, evidence, active time, description, feature columns, map and location columns, `ignored`), so schema upgrades are explicit `ALTER TABLE` steps: v2 seeds sources, v3 adds feature columns, v4 map columns, v5 location columns, v6 `ignored`, v7 seeds the new megveszLAK sources. There is no cloud account; `allowBackup` is off.

A one-time upgrade routine (`restoreAutomaticSourcesForUpgrade`, guarded by a preference flag) recreates missing built-in source rows, re-enables automatic sources, resets their sync timestamps and triggers a fresh scan; Facebook and manual entries stay manual.

## Pages: no database at run time

The static site has only `data/state.json` and `data/crime/<sha256(url)[:32]>.json` files. See [Static snapshot](static-snapshot.md).
