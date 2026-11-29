# HTTP API

The web server exposes a small JSON API used by `bridge.js`. It is an internal interface (no stability promise), documented here for debugging and scripting. All endpoints except `/health` require Basic auth.

```sh
curl -u any:$APP_PASSWORD http://localhost:8080/api/state | python3 -m json.tool | head
```

## `GET /health`

No auth. `200 {"ok": true, "service": "erdo-otthon-web"}`. Used by the container healthcheck.

## `GET /api/state`

Returns the whole state:

```json
{
  "sources":  [{ "id": 1, "name": "…", "url": "…", "type": "koltozzbe", "enabled": true, "lastSync": 1764400000000, "status": "OK · 24 hirdetés · 3 új" }],
  "listings": [{ "url": "…", "…": "…", "sourceId": 1, "saved": false, "ignored": false,
                 "firstSeen": 0, "lastSeen": 0,
                 "crimeSummary": { "count": 0, "monthly": [], "trend": "…" },
                 "nearby": { "transit": [], "shopping": [] },
                 "trust": { "level": "ok", "signals": [] } }],
  "crimeData":  { "…": "snapshot metadata" },
  "nearbyData": { "transitSource": "…", "transitValidTo": "2027-01-01", "shoppingSource": "OpenStreetMap", "shoppingRetrieved": "2026-11-17" },
  "refreshing": false
}
```

`crimeSummary` and `nearby` appear only for listings with a point inside the data box. Times are Unix milliseconds.

## `GET /api/crime-map?url=<listing url>`

Dated police points within 1 km of the listing.

```json
{ "available": true, "latitude": 47.5, "longitude": 19.1, "count": 37, "plotted": 37, "truncated": false,
  "first": "2025.11.16", "last": "2026.10.17", "retrieved": "2026.11.17",
  "events": [{ "latitude": 47.5, "longitude": 19.1, "date": "2026.10.01", "category": "Lopás" }],
  "url": "…" }
```

If unavailable: `{ "available": false, "message": "…" }` (unknown listing, no coordinates, or outside the data box).

## `POST /api/action`

`Content-Type: application/json`, body ≤ 128 000 bytes, `Origin` (if sent) must equal `Host`. Body is `{"action": "<name>", …}`.

| `action` | Parameters | Effect |
| --- | --- | --- |
| `addSource` | `raw: {name, url, type: "json"\|"rss"}` | Add a feed (validated HTTPS/public host) |
| `addFacebookGroup` | `raw: {name, url}` | Save a `facebook.com/groups/…` source |
| `importFacebookPosts` | `raw`: collector JSON (string or object) | Import posts; returns a summary message |
| `removeSource` | `id` | Delete a source **and its listings** |
| `setEnabled` | `id`, `enabled` | Enable or disable a source |
| `toggleSaved` | `url` | Flip saved |
| `ignoreListing` / `restoreListing` | `url` | Hide / unhide |
| `addManual` | `raw`: listing object, optional `groupSourceId` | Add or update a listing |
| `refresh` | – | Start a refresh (no-op message if one is running) |
| `refreshLocation` | `url` | Not supported on web (returns an error explaining why) |

Success: `200 {"ok": true, "message": "…"}`. Errors:

| Status | Meaning |
| --- | --- |
| 400 | Validation failure — `{"error": "…"}` (Hungarian text) |
| 401 | Missing/incorrect credentials |
| 403 | Origin does not match Host |
| 404 | Unknown path or asset |
| 409 | Source URL already exists |

## Static assets

Any other `GET` path is served from `web/assets/` (default `index.html`), with `nosniff` and a strict CSP.
