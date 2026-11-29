# Static snapshot

The GitHub Pages site is the same UI served from files, with a different bridge. `web/build_static.py` produces it.

## Build steps

1. Point `DATA_DIR` at the database's directory and import `server` (so settings apply).
2. Construct a `WebApp` around the (cached) database. Unless `--skip-fetch` is given, run `_refresh_worker()` **synchronously**: fetch sources, upsert, locate/geocode, detail checks, trust analysis.
3. Re-run `locate_listings()` (cheap, from the geocode cache) and `apply_trust()`.
4. Take `state()` and make it public-safe:
    - drop `facebook` and `manual` sources and their listings;
    - force `saved=false`, `ignored=false` on every listing;
    - add `static.generatedAt`.
5. Replace the output directory with a copy of `web/assets/`, install `static-bridge.js` **as** `bridge.js`, add `.nojekyll`.
6. Write `data/state.json`, and one `data/crime/<sha256(url)[:32]>.json` per located listing (the police map is precomputed because there is no server to ask).

```text
_site/
├── index.html  app.js  style.css  leaflet.*
├── bridge.js            ← static-bridge.js
└── data/
    ├── state.json
    └── crime/<hash>.json
```

## Runtime behaviour

`static-bridge.js` implements `window.Native` over those files:

| Call | Behaviour |
| --- | --- |
| `ready` / `getState` / `refresh` | `fetch("data/state.json")`, then publish it with the visitor's choices merged in |
| `toggleSaved`, `ignoreListing`, `restoreListing` | Stored in `localStorage` key `erdo-otthon-static-choices` and re-published |
| `crimeMap(url)` | SHA-256 the URL in the browser, fetch the matching `data/crime/<hash>.json` (404 → "no map location") |
| `addSource`, `addFacebookGroup`, `removeSource`, `setEnabled`, `addManual`, `refreshLocation` | Show a read-only message |
| `open(url)` | Open `http(s)` links in a new tab |

The header banner shows the snapshot's generation time.

## State across builds

The CI job caches `.cache/foresthome.sqlite3` between runs (`actions/cache`), so `first_seen` survives and geocoding is not repeated for known addresses. The cache key is per-run with a prefix restore, so each build starts from the previous one. If the cache is evicted, the next build starts from scratch and simply takes longer.
