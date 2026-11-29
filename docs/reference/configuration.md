# Configuration

The web server reads its settings from environment variables. With Docker Compose, put them in `.env` (see `.env.example`); Compose forwards the ones listed below.

## Compose variables (`.env`)

| Variable | Default | Description |
| --- | --- | --- |
| `APP_PASSWORD` | *(required)* | Shared password for HTTP Basic auth; any username is accepted. Compose fails to start if unset. |
| `WEB_BIND` | `127.0.0.1` | Host interface the port is published on. Use `0.0.0.0` only behind an HTTPS proxy. |
| `WEB_PORT` | `8080` | Host port. |
| `REFRESH_INTERVAL_SECONDS` | `21600` | Seconds between automatic refreshes. Values below 900 are raised to 900. |
| `AUTO_REFRESH_ON_START` | `true` | Run a refresh at start and then periodically. `false`/`0`/`no` disables the scheduler (manual **↻** still works). |

## Server variables (`web/server.py`)

Set these directly when running outside Compose, or add them to the `environment:` block of `compose.yaml`.

| Variable | Default | Description |
| --- | --- | --- |
| `DATA_DIR` | `web/data` (Compose: `/data`) | Directory for `foresthome.sqlite3`. |
| `PORT` | `8080` | Listening port inside the process. |
| `GEOCODE` | `true` | Set `false` to disable OSM Nominatim lookups; listings fall back to area placement. |
| `GEOCODER_URL` | `https://nominatim.openstreetmap.org/search` | Nominatim-compatible endpoint. Use your own instance for heavy use; the public one allows ≤ 1 request/s. |
| `GEOCODE_LIMIT_PER_REFRESH` | `120` | Max geocoding lookups per refresh. |
| `DETAIL_LIMIT_PER_REFRESH` | `80` | Max detail pages fetched for advertiser/photo checks per refresh. `0` disables. |
| `PHOTOS_PER_LISTING` | `6` | Max photos scanned per listing. `0` disables photo checks. |

!!! note
    `GEOCODE*`, `DETAIL_LIMIT_PER_REFRESH` and `PHOTOS_PER_LISTING` are not in `compose.yaml`'s `environment:` list, so adding them to `.env` alone has no effect — add them to the compose file too.

## Fixed values

| Value | Setting |
| --- | --- |
| Source fetch parallelism | 4 |
| Detail check parallelism | 3 |
| Feed timeout / size | 18 s / 2 MB |
| Detail page / photo size | 3 MB / 6 MB |
| Detail recheck | 7 days (6 h after an error) |
| Geocode miss retry | 30 days |
| Listings returned to the UI | 1 000 newest |
| Facebook import | ≤ 300 posts, ≥ 30 characters each |

## Docker volume and ports

| Item | Value |
| --- | --- |
| Volume | `erdo-otthon-data` → `/data` |
| Container port | 8080 |
| Health endpoint | `GET /health` → `{"ok":true,"service":"erdo-otthon-web"}` |
| User | uid/gid 10001, read-only root FS |

## Android

There are no runtime settings. Filters (area, rooms, rent, features, *show unknown*) and the theme are stored on the device. Build-time identifiers live in `app/build.gradle` (`versionCode 20`, `versionName 0.17.0`) and `build-manual.sh`.
