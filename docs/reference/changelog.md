# Changelog

Release notes reconstructed from the project's former README, newest first. Version numbers are the Android `versionName`; the web version follows the same numbering.

## 0.17.0

- Nine automatic **megveszLAK** searches: Budapest rentals up to 250 000 Ft, owner-listed (*magánszemélytől*), cheap rentals, District XVII, and Vecsés, Gyál, Üllő, Gyömrő and Monor. Existing installs receive them through a database upgrade (web: on server start) without re-enabling sources you switched off.
- The **Search** tab lists 15 watched Facebook rental groups as group-search shortcuts. After joining a group, save its `facebook.com/groups/…` link under Sources. Groups are still not polled.
- Rákosliget, Rákoscsaba, Rákoshegy, Rákoskert recognised as XVII. kerület neighbourhoods.
- **Web:** reads district, nearby town and street from listing text; geocodes streets with OSM Nominatim (cached, validated against the area), otherwise falls back to the whole district/town area from `web/places.tsv`, with an explicit precision label. Android keeps its device-geocoder logic.
- **Web:** advertiser and photo checks on each listing; **closed Facebook groups** import via a bookmarklet; GitHub Pages static snapshot; CI workflow.

## 0.16.0

- Persistent light/dark themes.
- Monthly police-event chart for the last year with a labelled three-month trend, and an in-app map of dated police points around each located listing (up to 500 most recent within 1 km; total uncapped).
- **Nem érdekel** hides a listing across refreshes; restore from **Mentettek**.

## 0.15.2

- Removed the unsupported `UNICODE_CHARACTER_CLASS` regex flag from all description patterns (Android compatibility for area, room, heating and amenity extraction).

## 0.15.1

- Fixed an Android regex-flag incompatibility that could stop every feed while normalising the first listing.
- Clearer HTTP 429 status; one-hour wait before retrying a rate-limited portal.

## 0.15.0

- Automatic polling of public search pages from ingatlan.com, Zenga, Jófogás, megveszLAK, Albérlet.hu, Otthontérkép and Ingatlanok.hu, in addition to Költözzbe. Site-specific HTML readers; sources enabled on upgrade and individually disableable. JS-only responses and blocks reported as source errors.

## 0.14.0

- One-time source recovery on upgrade: recreate missing built-in sources, re-enable automatic ones, reset sync timestamps and rescan. Facebook and manual entries stay manual.

## 0.13.0

- Initial refresh progress; when no listings exist, each enabled feed's last status is shown on the results screen with a refresh action.
- The scraper reports when portal cards fail to match instead of returning an unexplained empty list.

## 0.12.0

- Listing retrieval independent of device geocoding: cards appear as soon as the source refresh completes; locations fill in later.
- Retry enabled sources on launch when the database has no listings, even after an earlier failed attempt.
- Count message and one-tap reset when filters hide every stored listing. Saved listings persist through failed refreshes.

## 0.11.0

- Automatic resolution of explicit Budapest district and neighbourhood: exact points only for street addresses; neighbourhood-only addresses drive area maps and centre-based amenities/police summaries. Csillaghegy (incl. *Csillag-hegy*) uses known bounds. Other neighbourhoods may use the Android geocoder, validated against the portal district polygon. Unlocated listings retried on launch.

## 0.10.0

- Retry detail extraction for portal listings lacking coordinates on launch (up to 15, 12 h cooldown) and a per-listing reload button. Successful retries update the record, preserve saved state and refresh mini-maps and summaries.

## 0.9.0

- Two maps per located listing card, including saved cards: neighbourhood map (area, 1 km ring, nearest BKK stops and shops) and a fixed Budapest context map. Loaded lazily and released when the list changes. No fabricated district pin for unlocated listings.

## 0.8.0

- Reads listing addresses; distinguishes portal points from approximate area locations. Dashed rectangles show area uncertainty; safety and nearby summaries for area-only listings are computed from the area centre and labelled. Android geocoder for exact street addresses, cached by address.

## 0.7.0

- Nearby public transport (BKK GTFS `2852.20261117`, CC BY 4.0) and shops (OSM, ODbL) from bundled snapshots; nearest three of each within 1 km / 1.2 km, straight-line.
- Police point-map summary (`CRIME_365_ALL_CRIME`) within 1 km; Android refreshes the layer at most weekly after the snapshot ages.

## 0.6.0

- **Map tab** with bundled Leaflet 1.9.4 (BSD 2-Clause) and on-demand OpenStreetMap tiles with attribution. Költözzbe detail-page coordinates saved as approximate points; Hermes JSON and manual imports may supply `latitude`, `longitude`, `locationLabel`.

## 0.5.0

- Individual Költözzbe listing pages fetched (up to four concurrent requests); description block and heating field read. Clear statements about heating, air conditioning, furnishing, storage, balcony/terrace and garden view extracted. Prose analysis also for JSON/RSS descriptions and shared posts.

## 0.4.0

- Dedicated **Facebook group list** under Sources: save a direct group URL, open externally, share a post into the app, filter by group. Removing a group removes its imported posts.

## 0.3.0

- Saved on-device filter panel (minimum area/rooms, maximum rent, heating, air conditioning, furnishing, storage, terrace/balcony, garden view) with a *show unknown data* option. Detail fields retained across database upgrades and accepted in manual import and Hermes JSON.

## 0.2.0

- Bundled Költözzbe result pages and a refresh on first launch (including upgrades from 0.1.1). In-app diagnostic screen for startup failures and WebView errors.

## 0.1.x

- Initial Android app: on-device listings, public feed polling (RSS/Atom/JSON incl. Hermes), duplicate-URL removal, criteria filtering and notifications.
