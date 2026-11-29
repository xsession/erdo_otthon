# Development

## Repository layout

```text
.
├── app/                      Android app (Java, no dependencies)
│   └── src/main/
│       ├── java/hu/codelayer/foresthome/   MainActivity, MonitorJob, FeedReader, Store, …
│       └── assets/           Shared UI (index.html, app.js, style.css, Leaflet) + data snapshots
├── web/                      Python web version
│   ├── server.py             HTTP server, parsing, geocoding, catalog, refresh
│   ├── trust.py              Advertiser / photo / scam checks
│   ├── build_static.py       GitHub Pages snapshot builder
│   ├── static-bridge.js      Read-only Native bridge for Pages
│   ├── places.tsv            OSM district/town areas
│   ├── assets/               Shared UI + bridge.js, fb-collector.js + data snapshots
│   └── tests/                unittest suites
├── tests/                    Front-end logic and snapshot tests, Java tests
├── docs/                     This documentation (MkDocs)
├── Dockerfile  compose.yaml  .env.example
├── build-manual.sh           Gradle-free APK build
└── .github/workflows/pages.yml   CI + Pages deployment
```

## Run the tests

```sh
python3 -m unittest discover -s web/tests -v     # server, parsing, trust, API
node tests/filter.test.cjs                       # status()/passesFilters() logic
python3 tests/nearby-snapshot.test.py            # BKK/OSM snapshot sanity
python3 tests/crime-snapshot.test.py             # police snapshot sanity
```

Syntax checks that CI also performs:

```sh
python3 -m py_compile web/server.py web/build_static.py web/trust.py
node --check web/assets/bridge.js web/static-bridge.js web/assets/fb-collector.js \
             web/assets/app.js app/src/main/assets/app.js
```

`tests/ListingDetailsTest.java` and `tests/PortalReaderTest.java` cover the Android extractors; run them with a JDK against the sources in `app/src/main/java`.

## Run the server without Docker

```sh
APP_PASSWORD=dev DATA_DIR=./web/data python3 web/server.py
# http://localhost:8080   (user: anything, password: dev)
```

## Working on the documentation

```sh
pip install -r requirements-docs.txt
mkdocs serve            # http://127.0.0.1:8000, live reload
mkdocs build --strict   # fails on broken links; output in _docs_site/
```

The theory pages cite function names (`normalize_listing`, `resolve_place`, `build_trust`, …); if you rename them, update the docs. Facts that change with data refreshes — snapshot dates, GTFS validity — live in [Neighbourhood context data](theory/context-data.md) and [Limitations](reference/limitations.md).

## Common changes

| Goal | Where |
| --- | --- |
| Add a built-in source | `DEFAULT_SOURCES` in `web/server.py`; `seedSources` and a DB version bump in `Store.java` for Android |
| Support a new portal's cards | `_server_rendered_cards` patterns (web), `FeedReader` (Android); add a fixture test |
| Detail/photo parsing for a portal | `parse_detail` and `PHOTO_PATTERNS` in `web/trust.py` |
| Add a scam phrase | `SCAM_PATTERNS` in `web/trust.py` |
| Add a nearby town | A `town` row in `web/places.tsv` (name, lat, lon, `south,west,north,east`) |
| Change what "verified" means | `status()` in **both** `app.js` copies, `MonitorJob.matches()`, and `tests/filter.test.cjs` |
| Add a bridge call | `window.Native` in `bridge.js`, `static-bridge.js` and `MainActivity.Bridge`; `WebApp.action` for the server |
| Update context snapshots | Replace the `.gz` in both asset folders, update the header line, run the snapshot tests |

## Releasing

Bump the version in `app/build.gradle`, `build-manual.sh` (`--version-code`, `--version-name`, output name), the user-agent strings in `server.py` and `MainActivity.java`, and add an entry to the [changelog](reference/changelog.md).
