# Architecture

## One UI, three hosts

The user interface is a single-page web app (`index.html`, `app.js`, `style.css`, bundled Leaflet 1.9.4). It does not know where its data comes from. It talks to a small global object, **`window.Native`**, and receives data through two callbacks, `window.receiveState(state)` and `window.NativeEvent(name, value)`. Each host supplies its own implementation of that bridge:

```mermaid
flowchart TB
    UI["Shared UI<br/>app.js · index.html · Leaflet"]
    UI -- "window.Native.*" --> B{{Bridge}}
    B --> AB["Android: MainActivity.Bridge<br/>@JavascriptInterface"]
    B --> WB["Web: bridge.js<br/>fetch /api/*"]
    B --> SB["Pages: static-bridge.js<br/>data/state.json + localStorage"]
    AB --> AS[("SQLite on device<br/>Store.java")]
    WB --> PY["server.py<br/>ThreadingHTTPServer"]
    PY --> WS[("SQLite in /data<br/>Store")]
    SB --> JS[("Prebuilt state.json<br/>+ crime/*.json")]
```

| Bridge call | Purpose |
| --- | --- |
| `ready()`, `getState()` | Push the full state to the UI |
| `refresh()` | Start a source refresh |
| `addSource`, `removeSource`, `setEnabled` | Manage feeds |
| `addFacebookGroup`, `importFacebookPosts` | Facebook group handling |
| `addManual`, `refreshLocation` | Manual import; location reload |
| `toggleSaved`, `ignoreListing`, `restoreListing` | Per-listing user choices |
| `crimeMap(url)` | Load dated police points for one listing |
| `open(url)` | Open an `http(s)` link externally (other schemes are dropped) |

The state is **pushed whole**: sources, listings (each already enriched with `crimeSummary` and `nearby`), snapshot metadata and a `refreshing` flag. The UI does filtering, status classification and rendering locally.

!!! note "Two copies of `app.js`"
    `web/assets/app.js` and `app/src/main/assets/app.js` are separate files that are currently almost identical (they differ in the "no map location" message, since the web server resolves places from text while Android uses the device geocoder). Keep them in step when changing shared behaviour; CI syntax-checks both.

## The web server

`web/server.py` is a single-file, dependency-free Python 3.12 server (standard library only, optional Pillow). Its main parts:

| Component | Role |
| --- | --- |
| `Handler` | `BaseHTTPRequestHandler`: auth gate, static assets, `/health`, `/api/state`, `/api/crime-map`, `POST /api/action` |
| `WebApp` | Application logic: `state()`, `refresh()`, `locate_listings()`, `check_details()`, `apply_trust()`, `import_facebook_posts()`, `action()` |
| `Store` | SQLite access with an `RLock`, WAL mode |
| `Catalog` | In-memory index of the bundled police/BKK/OSM snapshots with a 0.01° grid |
| `normalize_listing`, `parse_feed`, `html_listings` | Turn raw input into listing records |
| `resolve_place`, `geocode_street`, `apply_*_location` | Place resolution |
| `trust.py` | Advertiser, scam-text and photo analysis |
| `places.tsv` | OSM district/town centres and bounding boxes |

Two background threads matter: the **periodic refresh** thread (one refresh at start if `AUTO_REFRESH_ON_START`, then every `REFRESH_INTERVAL_SECONDS`) and the per-refresh **worker** thread. A non-blocking lock ensures only one refresh runs at a time.

## Data flow in one picture

```mermaid
flowchart LR
    S[Enabled sources] -->|fetch ≤4 parallel| P[parse_feed / html_listings]
    P --> N[normalize_listing]
    N --> U[(upsert listings)]
    U --> L[locate_listings<br/>geocode + area]
    L --> D[check_details<br/>advertiser + photos]
    D --> T[apply_trust]
    T --> ST[state snapshot<br/>+ Catalog context]
    ST --> UI[UI]
```

Details of each stage are in the following pages.
