# Android internals

The Android app (`hu.codelayer.foresthome`, Java only, no libraries, min SDK 26) is a native shell that hosts the shared UI in a `WebView` and owns the data, networking and background work.

| Class | Responsibility |
| --- | --- |
| `MainActivity` | Creates the WebView, exposes `Native` via `@JavascriptInterface` (`Bridge`), handles `ACTION_SEND` shares, starts refresh and location/police threads, shows a diagnostic screen on startup failure |
| `MonitorJob` | `JobService`: the 6-hour periodic refresh, `refresh()`, location hydration, the notification rule `matches()` |
| `FeedReader` | HTTPS fetch and parsing of JSON, RSS/Atom, Költözzbe and portal HTML; Költözzbe detail-page enrichment |
| `ListingDetails` | Conservative extraction of heating and amenities from description prose |
| `LocationResolver` | District/neighbourhood/street parsing and the device-geocoder lookup |
| `Store` | SQLite (`foresthome.db`) with versioned migrations |
| `NearbyData` | BKK stops and shops from the bundled snapshot |
| `CrimeData` | Police 365-day layer: bundled snapshot plus a weekly refresh |
| `RegexCompat` | Android-safe regex flags (the `UNICODE_CHARACTER_CLASS` flag is unsupported) |

## Start-up sequence

1. `Store` opens; a one-time flag runs the source-recovery upgrade.
2. The WebView loads `file:///android_asset/index.html`; `Native` is injected. JavaScript and DOM storage are on; file and content access are off.
3. `MonitorJob.schedule` registers job **701** (`setPeriodic(6 h)`, any network, not persisted).
4. A background thread runs `MonitorJob.refresh` **if the database has never produced listings** (an earlier failed attempt does not suppress retry), then retries missing locations for up to 20 listings.
5. Another thread refreshes the police layer if its 7-day timer is due.
6. On Android 13+ the notification permission is requested.

State flows to the UI by `window.receiveState(json)`; events (`busy`, `error`, `sharedUrl`, `sharedDescription`, `crimeMap`) by `window.NativeEvent`.

## Differences from the web server

| Aspect | Android | Web |
| --- | --- | --- |
| Scheduling | `JobScheduler` | Python thread |
| Költözzbe detail pages | Fetched (4 parallel); description, heating, coordinates | Used for trust checks only |
| Geocoding | Device `Geocoder`, after cards are stored | Nominatim, cached, ≤ 1 req/s |
| Advertiser/photo checks | None | Yes |
| Notifications | Yes | No |
| Share-to-import | Yes (`ACTION_SEND`) | Bookmarklet and form |
| Facebook bookmarklet import | No | Yes |
| Police layer refresh | Weekly, from the police API | Bundled snapshot only |

## Detail extraction (Költözzbe)

Per listing page the app reads the description block and the heating field, then `ListingDetails` maps clear statements to heating, air conditioning, furnishing, storage, balcony/terrace and garden view, plus conservative area/room extraction. The full description replaces the card snippet; the source status reports how many descriptions were readable (`· N leírás · M nem olvasható`). If a detail page fails the card stays, with unknown fields unknown. Detail prose takes precedence over a generic heating label.

## Location hydration

Listings that still lack coordinates are retried on launch (batches of up to 20, with a 12 h cooldown per URL kept in `SharedPreferences`), and the card's reload button runs `hydrateOne`. A success updates the existing record in place, preserving saved/ignored state, then redraws mini-maps and summaries. Failures on a manual retry are reported rather than silent.

## Notifications

See [Match status](match-status.md#android-notifications-use-a-stricter-fixed-rule). Channel `newhomes`, notification id 701, tap opens `MainActivity`.
