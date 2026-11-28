# ErdőOtthon — Android source

Budapesti, erdőközeli lakások közös keresője. The app stores listings on the device, polls public listing pages and RSS/Atom or JSON feeds (including a Hermes-produced feed), periodically refreshes enabled sources, removes duplicate URLs, filters by the housing criteria, and can notify about newly matching listings.

## Dockerized website

The project also includes a browser-based version with a Python web backend. See [README-WEB.md](README-WEB.md) for Docker Compose deployment, password setup, persisted data, and source limitations.

## What it actually monitors

- **Automatic:** three Költözzbe searches plus public listing pages from ingatlan.com, Zenga, Jófogás, megveszLAK, Albérlet.hu, Otthontérkép, and Ingatlanok.hu. The app also accepts public RSS/Atom or JSON feeds under Sources. Portal pages are parsed from their public HTML cards, fetched on first launch and then roughly every six hours. Portal changes, JavaScript-only pages, rate limits, or access blocks appear as source errors in the Sources tab; a failed portal never counts as a successful empty search.
- **Manual import:** share a listing URL to ErdőOtthon from a browser, then enter its details; the app does not infer unsupported facts from the URL. Facebook posts can be assigned to a saved group.
- **Search shortcuts:** the same property portals and Facebook Marketplace/group search also open in the browser. Facebook login-only Marketplace and private group contents are not scraped; import an individual post by sharing its link to the app.

There is no generic API that covers all portals and private Facebook groups. A Hermes instance can publish the JSON format below from its own connectors, and the app can consume that endpoint. A phone-reachable HTTPS URL is needed. The user must verify an individual listing is still active; a successfully downloaded result page does not prove this. Built-in results are labeled **Tisztázandó** until forest walking distance and active status are checked. The sale search's 80 M Ft asking-price cap is a broad candidate filter; financing depends on the user's cash contribution and eligibility.

## Build

Open this directory in Android Studio with Android SDK 35 and JDK 17, sync Gradle, then run the `app` configuration. The project uses Android Gradle Plugin 8.7.3 and Java only. Build from CLI with `gradle assembleDebug` after setting `ANDROID_HOME`.

Alternatively, `ANDROID_SDK_ROOT=/path/to/sdk ./build-manual.sh` uses installed platform 36 and build tools 36.0.0 to generate an APK without Gradle. It requires a Java runtime containing the `jdk.compiler` module and `keytool`.

The manual build has produced an APK and verified its signature and archive contents. No Android device or emulator was available in this environment, so launch and network behavior on a phone remain untested.

Version 0.2.0 bundles Költözzbe result pages and starts a refresh on first launch, including upgrades from 0.1.1. The in-app diagnostic screen displays startup failures and WebView errors. If it appears, copy or screenshot the shown stack trace. For crashes that close the app before the screen appears, capture Android Studio Logcat filtered to `hu.codelayer.foresthome` or run `adb logcat -d -b crash -v time` after reproducing the failure.

Version 0.3.0 adds a saved on-device filter panel for minimum area, minimum rooms, maximum monthly rent, heating type, air conditioning, furnishing, storage, terrace/balcony and garden view. By default, unknown feature values remain visible, but they are never presented as confirmed. Turn off the unknown-data option to require explicit values. Filters apply to collected results; the three bundled search URLs still have their own 60 m², three-room site query and price caps. Reducing the app's local minimum does not retrieve listings excluded by those search URLs. The detail fields are retained across database upgrades and available in manual import and Hermes JSON. The Költözzbe listing-card text can supply them only when it explicitly says so; most values may remain unknown.

Version 0.4.0 adds a dedicated Facebook group list under Sources. Add a direct `https://www.facebook.com/groups/<id-or-name>` URL and a label. Open saved groups externally, share an individual post into the app, select its group in the import form (automatically preselected for group post URLs), and filter collected posts by group. Removing a group also removes its imported posts. Group memberships, private content and login are handled by Facebook outside this app; saved groups are not polled by the scheduled refresh. An authorized Hermes connector may instead provide a separate JSON feed for posts it is allowed to read.

Version 0.5.0 fetches individual Költözzbe listing pages (up to four concurrent requests per result source) and reads the advert's description block and heating field. It extracts clear statements about heating, air conditioning, furnishing, storage, balcony/terrace, and garden view. The full description replaces the short search snippet; the source status shows how many descriptions were readable. If a detail page fails, its search card remains available and unknown fields stay unknown. JSON/RSS descriptions and pasted/shared post text are analyzed to fill missing attributes, with conservative area/room extraction. Structured data is retained when provided; Költözzbe prose takes precedence over a generic heating label. Refresh old listings to populate the new details. This additional network work may delay the first full refresh. Price, forest distance and live status are not inferred from prose.

Version 0.6.0 adds a map tab. Költözzbe's own detail-page map coordinates are saved as approximate points; Hermes JSON and manual imports can supply `latitude`, `longitude` and `locationLabel`. Listings without coordinates remain in the list and are counted below the map, without a fabricated location or local safety summary. The map uses bundled Leaflet 1.9.4 (BSD 2-Clause; license in `app/src/main/assets/leaflet-LICENSE.txt`) and on-demand OpenStreetMap raster tiles with visible attribution and WebView caching. No tiles are prefetched.

Version 0.7.0 adds nearby public transport and shopping. The bundled BKK GTFS snapshot (feed version `2852.20261117`, published 2026-11-16, valid through 2027-01-01) supplies stops and route names; source: https://bkk.hu/gtfs/budapest_gtfs.zip, licensed CC BY 4.0. The bundled OpenStreetMap shop snapshot was downloaded 2026-11-17 with a single Overpass bbox query for supermarkets, convenience/grocery shops, greengrocers, bakeries, butchers, and malls; OSM data is ODbL. The app lists the nearest three of each (up to five stored for map display), within 1 km of BKK stops and 1.2 km of shops. Distances are straight line, not pedestrian route distances; a nearby stop does not establish a useful service frequency. Tap a listing marker to display its nearby stops (blue) and shops (orange). These snapshots are not live and the app warns when the BKK GTFS validity ends. The BKK route planner and OSM links help check current conditions. No external nearby data lookup is performed per listing.

The nearby public-safety description counts official police point-map events within a 1 km circle around the listing's approximate point, using the `CRIME_365_ALL_CRIME` layer. The bundled Budapest-area snapshot was downloaded on 2026-11-17; its event dates run from 2025-11-16 to 2026-10-17. Data source: https://terkep.police.hu/portal/open-data-api and https://terkep.police.hu/portal/bunugyi (Rendőrségi Térképtár, source attribution required). The app tries to refresh that 365-day layer at most once per seven days after the bundled snapshot ages; a failed refresh keeps the last snapshot. Dates and leading event categories are shown per listing, with a stale warning if the last event is more than 60 days old. These are published map points and not a complete crime census, a population-adjusted rate, or a measure of an individual's safety. An approximate listing coordinate and the reporting delay both limit local interpretation.

## Feed contract for Hermes

The endpoint may return an array or `{ "listings": [...] }` (also accepts `items`). UTF-8 JSON, HTTP 200, no authentication stored in the app. Example:

```json
{
  "listings": [
    {
      "url": "https://example.org/listing/123",
      "title": "XVI. kerület, háromszobás házrész",
      "district": "XVI.",
      "kind": "rent",
      "priceHuf": 240000,
      "areaM2": 83,
      "rooms": 3,
      "heating": "gas",
      "airConditioning": true,
      "furnished": false,
      "storage": null,
      "terrace": true,
      "gardenView": null,
      "forest": "Cinkotai-kiserdő",
      "forestWalkMinutes": null,
      "forestEvidence": "",
      "activeVerifiedAt": "2026-11-17T08:00:00+01:00",
      "description": "Két szoba egymásból nyílik"
    }
  ]
}
```

`kind` is `rent` or `sale`; `priceHuf` is monthly rent for `rent` and asking price for `sale`. A forest is **verified** only when `forestWalkMinutes` and a nonempty `forestEvidence` are both supplied. Unknown area, rooms, or rent are shown as *needs review*, never as a confirmed match. `activeVerifiedAt` is a source assertion shown separately; the app does not fabricate it. A confirmed rental match and notification additionally require a verification timestamp within the last seven days. Sale listings stay in review because loan eligibility is unknown. Users may enter an assumed cash contribution to see a 3%/25-year estimate, with a 50 M Ft principal ceiling; the estimate does not establish program eligibility. URLs must be HTTP(S).

The optional `heating` enum is `gas`, `district`, `electric`, `heatpump`, or `other`; omitted/unknown uses null. `airConditioning`, `furnished`, `storage`, `terrace`, and `gardenView` are JSON booleans or null. Do not infer a negative value merely because an advert does not mention the feature.

## Limits and data handling

Feed polling uses Android JobScheduler roughly every six hours, subject to battery and connectivity scheduling. Manual Refresh runs immediately. Data is kept in an app-private SQLite database; there is no cloud account. HTTPS is required for feed URLs. Add only endpoints you trust, as their listing metadata is stored locally. A source error appears in the Sources tab and does not silently erase old listings.

Version 0.8.0 reads the listing address and distinguishes portal points from approximate area locations. A named Csillaghegy listing without point uses the Csillaghegy OSM/Nominatim neighborhood bounds (snapshot 2026-11-17); it does not mislabel the portal’s broad III district polygon as Csillaghegy. Other polygon-only listings use the portal-marked polygon bounding box and explicitly label its broad precision. Dashed map rectangles show area uncertainty. Safety and nearby summaries for area-only listings are computed from the area center and are labeled accordingly; they cannot establish conditions at the unknown property. For exact street addresses without a source map point, the Android device geocoder is queried during refresh and successful results are cached by address; unavailable or ambiguous geocoding retains the marked area. A geocoded street address is an estimate, not a verified building entrance.

Version 0.9.0 adds two maps to each located listing card, including saved cards: a neighborhood map with the listing area, 1 km ring, nearest BKK stops and shops, and a fixed Budapest-wide context map. Neighborhood bounds are dashed and explicitly approximate. Maps load when their cards enter view and are released when the result list changes. Listings without a trusted location show an explicit message rather than a fabricated district pin.

Version 0.10.0 retries detail extraction for existing portal listings lacking stored coordinates on launch (up to 15, with a 12 hour cooldown) and offers a per-listing immediate location reload button. Successful retries update the existing record and preserve its saved state, then refresh both mini maps and neighborhood summaries. Portal failures are reported on manual retry instead of silently presenting only old listing snippets.

Version 0.11.0 automatically resolves a listing's explicit Budapest district and neighborhood: exact address points take priority only for street addresses; a neighborhood-only address drives area maps and center-based amenities and police summaries. Csillaghegy uses its known neighborhood bounds (including the Csillag-hegy spelling). Other named neighborhoods can use the Android geocoder for an approximate center and clearly estimated area, validated against the portal district polygon where available. Existing unlocated portal listings are retried automatically on launch; there is no required manual map search. A conflicting or absent place name is never silently treated as a precise property location.

Version 0.12.0 keeps listing retrieval independent of device geocoding: listing cards appear as soon as the source refresh completes, and missing locations fill in later. The app retries enabled sources on launch when the database has no listings, even when an earlier failed attempt set a sync timestamp. When stored listings exist but active filters hide all of them, the result count says so and offers a one-tap reset. Existing saved listings remain stored during failed refreshes.

Version 0.13.0 shows initial refresh progress and, when no listings exist, displays each enabled feed's last status directly on the results screen with a refresh action. The scraper now reports when portal cards fail to match the expected fields instead of returning an unexplained empty list.

Version 0.14.0 performs a one-time source recovery on upgrade: it recreates missing built-in source rows, re-enables automatic sources, resets their sync timestamps, and starts a fresh scan. The choice is applied once for this upgrade; users can disable individual feeds again afterward. Facebook and manual-import entries remain manual.

Version 0.15.0 automatically polls the public search pages from ingatlan.com, Zenga, Jófogás, megveszLAK, Albérlet.hu, Otthontérkép, and Ingatlanok.hu, in addition to Költözzbe. Site-specific HTML readers extract listing links, visible prices, sizes, room counts, and location text where the page exposes them. Sources are enabled on upgrade and can then be disabled individually. A JavaScript-only response or portal block is reported in the source status; Facebook remains a manual, share-to-import source.

Version 0.15.1 fixes an Android regex-flag incompatibility that could stop every feed while normalizing the first listing. It also shows a clearer rate-limit status for HTTP 429 and waits one hour before retrying a rate-limited portal.

Version 0.15.2 removes the unsupported `UNICODE_CHARACTER_CLASS` regex flag from all listing description patterns. This Android compatibility fix covers area, room, heating, and amenity extraction.

Version 0.16.0 adds persistent light and dark themes, a monthly police-event chart for the last year (with a clearly labeled three-month trend comparison), and an in-app map of the dated police event points around each located listing. The per-listing **Nem érdekel** action hides it from results and saved cards while keeping its choice across feed refreshes; dismissed listings can be restored from the Mentettek tab. The police layer shows up to the 500 most recent points within 1 km; the displayed total remains uncapped. These official point-map records are approximate and incomplete, and the trend is descriptive rather than a safety score.

Version 0.17.0 adds nine automatic megveszLAK searches: Budapest rentals up to 250 000 Ft, owner-listed (magánszemélytől) and cheap Budapest rentals, District XVII, and the nearby towns Vecsés, Gyál, Üllő, Gyömrő and Monor. Existing installs receive them through a database upgrade (web: on server start) without re-enabling sources the user switched off. The Search tab lists 15 watched Facebook rental group names as Facebook group-search shortcuts; after joining a group, save its `facebook.com/groups/…` link under Sources. Facebook groups are still not polled. Rákosliget, Rákoscsaba, Rákoshegy and Rákoskert are recognised as District XVII neighbourhoods.

The web version (Docker and GitHub Pages) now reads the Budapest district, nearby town and street from listing text. It geocodes streets with OSM Nominatim, caching results and validating them against the district or town area. Otherwise it falls back to the whole district or town area from the bundled `web/places.tsv` OSM snapshot, so listings appear on the map with an explicit precision label. The Android app keeps its own device-geocoder logic.
