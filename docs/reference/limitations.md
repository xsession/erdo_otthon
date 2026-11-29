# Limitations

Honest boundaries of what ErdőOtthon knows and does.

## What is not automated

- **Facebook Marketplace and private groups** are not scraped. Group search shortcuts, saved groups, share-to-import and the bookmarklet are all user-driven. Saved groups are not polled.
- **A phone-reachable HTTPS URL** is required for a Hermes endpoint to be consumed by the Android app. There is no generic API covering all portals and private Facebook groups.
- **Liveness and forest proximity** are not checked by the app. A downloaded result page does not prove an advert is active. Built-in results stay **Tisztázandó** until you (or a feed) supply forest walking distance with evidence and a recent active verification.

## Portal scraping

- Portals are read from their public HTML cards. A layout change, JavaScript-only rendering (Zenga's app shell, for example), rate limiting (HTTP 429) or an access block shows up as a **source error** in the Sources tab. It is never treated as a successful empty search and never erases stored listings.
- Sale searches use an 80 M Ft asking-price cap as a broad candidate filter; financing depends on your cash contribution and eligibility.
- Filters only narrow what was collected; the bundled Költözzbe searches carry their own 60 m², three-room and price caps.
- The result list is capped at the 1 000 most recently first-seen listings.
- Listings that disappear from a portal are not removed.

## Location

- A **point** from a portal is trusted; a geocoded **street/house number** is an *estimate*, not a verified building entrance; an **area** is a district/town/neighbourhood rectangle and its centre says nothing about the property.
- Nominatim results are validated against the district/town box, but ambiguous or failed lookups fall back to area placement.
- Geocoding is rate-limited to one request per second and per-refresh budgeted, so large first refreshes fill locations in gradually.
- Context data exists only inside 47.3–47.7 N, 18.8–19.4 E; towns such as Monor get a map placement but no police, transit or shop panels.

## Context data

- **Static snapshots.** BKK GTFS (valid to 2027-01-01), OSM shops (2026-11-17), and the police layer (events to 2026-10-17) are not live. The app warns when the GTFS validity ends or the police data is more than 60 days old.
- **Distances are straight lines**, not walking routes. A nearby stop does not imply useful service frequency.
- **Police points** are published map events: not a full crime census, not population-adjusted, not a safety measure for any person. An approximate coordinate and reporting delay limit interpretation. Trends compare two three-month windows and are descriptive only.

## Trust signals

- Free tools cannot reliably decide whether a photo is AI-generated or edited, and portals often strip metadata. **No signals ≠ genuine.**
- Perceptual duplicate detection needs Pillow; the Docker image does not include it, so only byte-identical photos match there.
- Advertiser and photo checks exist only in the web version, and only for automatic portal sources.

## Platform

- Docker/web: one shared password and one shared list; no per-user accounts.
- GitHub Pages: public, read-only, snapshot every six hours; saved/hidden live in each visitor's browser.
- Android: no emulator or device was available when the app was built, so launch and network behaviour on real phones is untested by the maintainers. Background polling timing is up to Android's scheduler (battery and connectivity).
- User-interface text is Hungarian only.

## Operating-practice reminders

- Add only feeds you trust.
- Respect Facebook group rules when collecting posts.
- Never transfer money before viewing a property.
