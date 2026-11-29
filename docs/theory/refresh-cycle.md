# Sources and refresh cycle

## Source types

Every source is a row with a `type` that selects how its body is parsed.

| Type | Examples | Parsed by |
| --- | --- | --- |
| `koltozzbe` | 3 bundled Költözzbe searches (rent flat, rent house, sale flat) | Dedicated card parser; Android also reads each detail page |
| `portal` | ingatlan.com, Zenga, Jófogás, Albérlet.hu, Otthontérkép, Ingatlanok.hu, 10 megveszLAK searches | Per-portal server-rendered card patterns, with a generic anchor fallback |
| `json` | Hermes or custom endpoint | `listings` / `items` array or a bare array |
| `rss` | Any RSS/Atom feed | `item` / `entry` elements |
| `facebook` | A saved group | **Not polled**; holds imported posts |
| `manual` | "Own import" bucket | **Not polled**; holds hand-added listings |

The 19 built-in sources are inserted with `INSERT OR IGNORE` on every start, so upgrades add newly shipped sources without re-enabling ones you switched off.

!!! info "Bundled search caps"
    The Költözzbe searches carry URL caps (`p2=250000` rent, `a1=60` m², `r1=3` rooms; sale `p2=80000000`), and the web card parser additionally drops cards with known area < 60, rooms < 2.5, or rent > 250 000 Ft. Sale price is a broad candidate filter only: financing depends on your own cash contribution and eligibility.

## When refreshes run

| Host | Trigger |
| --- | --- |
| Web | At start (if `AUTO_REFRESH_ON_START`), then every `REFRESH_INTERVAL_SECONDS` (default 21 600 s = 6 h, minimum 900 s), plus the **↻** button |
| Android | `JobScheduler` periodic job, ~6 h, any network, not persisted across reboot; on launch when the database is empty; **↻** button |
| Pages | The GitHub Actions workflow, every 6 h |

Only one refresh can run at a time. A request while one is running returns *"A forrásfrissítés már fut."*.

## The web refresh pipeline

`WebApp._refresh_worker` runs these stages in order:

1. **Fetch** all enabled sources, up to **4 in parallel**. Each fetch has an 18 s timeout and a 2 MB body cap.
2. **Parse and upsert** each source's rows. The source's status becomes `OK · N hirdetés · M új`, or `Hiba: …`.
3. **`locate_listings`** — re-resolve places and geocode streets. See [Locating a listing](location.md).
4. **`check_details`** — fetch up to `DETAIL_LIMIT_PER_REFRESH` (80) detail pages and up to `PHOTOS_PER_LISTING` (6) photos each, three listings at a time.
5. **`apply_trust`** — compute advertiser/photo signals across the whole set.

Context data (nearby stops, shops, police summary) is **not** computed during refresh: `state()` derives it on demand from the in-memory catalog.

## Failure handling

- A failed source never counts as an empty successful search and **never deletes** stored listings. Its status shows on the **Források** tab, and on the results screen while the list is empty.
- Portal blocks, JavaScript-only pages and layout changes surface as errors such as *"A portál válaszában nem találtam feldolgozható nyilvános hirdetéskártyát."* or, for Zenga's JS shell, a specific message.
- **HTTP 429** is reported as rate-limiting (with `Retry-After` when sent). If a source failed with 429 less than an hour ago and fails again, its status is left unchanged so the cause stays visible. Android goes further and skips a rate-limited portal for that hour.
- Detail checks: a failed page is retried after 6 h, a successful one after 7 days.

## Android differences

Android's refresh (`MonitorJob.refresh`) is sequential per source and, for Költözzbe, fetches each listing's detail page (4 concurrent) to read the advert description, heating and approximate coordinates. It resolves exact addresses with the **device geocoder** after the cards are stored. There is no advertiser/photo analysis on Android. See [Android internals](android.md).
