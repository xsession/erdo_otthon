# 2. Run your own server

In this tutorial you start the Docker web app, sign in, and watch the first refresh populate the list.

## Prerequisites

- Docker Engine and Docker Compose.
- A clone of the repository.

## Steps

1. **Create your settings file.**

    ```sh
    cp .env.example .env
    ```

2. **Set a long, unique password** in `.env`:

    ```ini
    APP_PASSWORD=correct-horse-battery-staple-1234
    ```

    Compose refuses to start if `APP_PASSWORD` is missing (`Set APP_PASSWORD in .env`).

3. **Start it.**

    ```sh
    docker compose up -d --build
    ```

4. **Open** <http://localhost:8080>. Your browser shows a Basic-Auth prompt. Enter **any username** and the password from `.env`.

5. **Watch the first refresh.** With `AUTO_REFRESH_ON_START=true` (the default) a refresh starts immediately. The results screen shows progress and, while the list is empty, each source's last status. A full first refresh can take a few minutes: it fetches 19 source pages, then up to 80 detail pages and their photos, then geocodes street addresses at one request per second.

6. **Check health** (no password needed):

    ```sh
    curl http://localhost:8080/health
    # {"ok":true,"service":"erdo-otthon-web"}
    ```

## Stopping, updating, resetting

| Goal | Command |
| --- | --- |
| Stop, keep data | `docker compose down` |
| Update to a new version | `git pull && docker compose up -d --build` |
| Wipe the database | `docker compose down -v` (**deletes** the `erdo-otthon-data` volume) |
| Follow logs | `docker compose logs -f` |

Your data lives in the named volume `erdo-otthon-data`, mounted at `/data`, so it survives rebuilds and restarts.

## Putting it on a server

By default the port binds to `127.0.0.1` only. To expose it:

1. Set `WEB_BIND=0.0.0.0` in `.env`.
2. Put an HTTPS reverse proxy in front (the password travels in a Basic-Auth header — never expose it over plain HTTP).
3. Have the proxy forward the `Host` header (the app rejects cross-origin POSTs whose `Origin` doesn't match `Host`) and leave authentication to the app.

!!! warning "One password, one shared list"
    There are no per-user accounts. Everyone with the password sees and edits the same saved/hidden state and sources.

See [Configuration](../reference/configuration.md) for every variable and [Security model](../theory/security.md) for the hardening that is already in the image.

## Next

[Find a home →](03-find-a-home.md)
