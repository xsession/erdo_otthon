# ErdőOtthon

Budapesti, erdőközeli lakások közös keresője — a shared finder for forest-adjacent homes in and around Budapest.

It polls public listing pages and RSS/Atom/JSON feeds (including a Hermes-produced feed), removes duplicates, extracts what each advert actually states, locates listings on a map with nearby transport, shops and police point-map context, flags common rental-scam signals, and labels every listing **verified** or **Tisztázandó** (to be clarified). Unknown stays unknown.

It comes in three forms sharing one UI:

- **Android app** — on-device SQLite, background polling, notifications, share-to-import.
- **Docker web app** — password-protected, shared list, closed Facebook group import.
- **GitHub Pages snapshot** — public, read-only, rebuilt every six hours.

## Quick start

```sh
cp .env.example .env        # set APP_PASSWORD to a long unique value
docker compose up -d --build
# open http://localhost:8080 (any username, the password from .env)
```

## Documentation

The full documentation lives in [`docs/`](docs/index.md) and is built with MkDocs:

```sh
pip install -r requirements-docs.txt
mkdocs serve
```

| Section | Contents |
| --- | --- |
| [Tutorials](docs/tutorials/index.md) | Try the snapshot, run Docker, find a home, add feeds, import Facebook posts, build the Android app, publish Pages |
| [Theory of operation](docs/theory/index.md) | Architecture, refresh cycle, normalisation, location, match status, context data, trust checks, storage, security, Android, static snapshot |
| [Reference](docs/reference/configuration.md) | Configuration, feed format, HTTP API, limitations, changelog |
| [Development](docs/development.md) | Layout, tests, common changes, releasing |

## Important caveats

- The app does not scrape Facebook Marketplace or private groups; you import posts yourself.
- A downloaded result page does not prove an advert is active or near a forest. Verify before acting, and never transfer money before viewing.
- Police, transport and shop data are bundled snapshots, not live feeds, and are not safety scores.

## License

See [LICENSE](LICENSE).
