# Security model

ErdőOtthon downloads URLs and renders text from the open web, and the server may sit on the internet. The design assumes **sources are untrusted** and **the network between you and the server is hostile unless you add TLS**.

## Authentication

- A single shared secret, `APP_PASSWORD`, checked with **HTTP Basic** on everything except `GET /health`. The username is ignored.
- The comparison uses `hmac.compare_digest` (constant time).
- If `APP_PASSWORD` is empty, auth is **off**. Compose refuses to start without it; if you run `server.py` directly, set it.
- There are no accounts, roles or per-user data. Treat the password like a household key.

!!! danger "Use HTTPS"
    Basic Auth sends the password on every request. Bind to `127.0.0.1` (the default) or terminate TLS at a reverse proxy. Do not expose `WEB_BIND=0.0.0.0` over plain HTTP.

## Request handling

| Control | Detail |
| --- | --- |
| CSRF | `POST /api/action` requires `Origin`, when present, to equal `Host`; otherwise 403 |
| Body limits | POST bodies must be 1–128 000 bytes JSON objects |
| Path traversal | Static files must resolve **inside** `web/assets`; anything else is 404 |
| Headers | `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, and a CSP restricting script/connect to `'self'` and images to `'self'`, `data:` and `tile.openstreetmap.org` |
| Logging | Query strings and source URLs are not logged |

## Outbound fetching (SSRF defence)

`validate_fetch_url` applies to **every** feed, detail page and photo, and again on every **redirect**:

- scheme must be `https`; no embedded credentials; port must be 443 or default;
- host must not be `localhost`, `*.localhost` or `*.local`;
- **all** DNS answers must be global addresses — private, loopback, link-local and reserved ranges are refused.

Further limits: 18–20 s timeouts, 2 MB per feed, 3 MB per detail page, 6 MB per photo, RSS with DTD/entity declarations rejected, and links opened from the UI restricted to `http(s)` with `noopener,noreferrer`.

!!! note "Known limitation"
    The DNS check and the connection are separate lookups, so a hostile DNS server could in theory change its answer between them (DNS rebinding). Only add feeds you trust.

## Container hardening

The Compose service runs as **non-root** (uid 10001), with a **read-only root filesystem** (only `/data` and a 16 MB `/tmp` tmpfs are writable), `cap_drop: ALL`, `no-new-privileges`, an `init` process, capped JSON logs, and a healthcheck. The image has no third-party Python packages.

## Data protection

- Personal names of advertisers are never stored or shown; only anonymous keys and company names.
- Facebook posts stay in the private database and are excluded from the public Pages build.
- Imported Facebook JSON is validated: marker `erdo-otthon-facebook`, `https` Facebook hosts, `/groups/<id>` paths only, ≤ 300 posts.
- Facebook credentials are never requested; the bookmarklet runs in your browser session and only reads already-rendered posts.

## Android

`usesCleartextTraffic=false`, WebView file and content access disabled, only `file:///android_asset/` is loaded in-app (all `http(s)` links open externally), `allowBackup=false`, and feed URLs must be HTTPS.
