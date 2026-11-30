# 7. Publish the Pages snapshot

You can host your own public, read-only copy that rebuilds itself every six hours.

## One-time setup

1. Fork or push the repository to GitHub.
2. In the repository go to **Settings → Pages → Build and deployment → Source: GitHub Actions**.
3. Go to **Actions → Tests and GitHub Pages snapshot → Run workflow** (or just push to `main`).

## What the workflow does

`.github/workflows/pages.yml` has three jobs:

```mermaid
flowchart LR
    T[test] --> B[build] --> D[deploy]
```

1. **test** — runs on every push and pull request: the Python unit tests, syntax checks (`py_compile`, `node --check`) and the front-end and data-snapshot tests.
2. **build** — only on `main`, on the six-hour schedule (`17 */6 * * *` UTC) and on manual runs. It restores the listing database from the Actions cache, installs Pillow (for perceptual photo hashes), runs `python3 web/build_static.py --out _site --db .cache/foresthome.sqlite3`, and saves the database back to the cache so first-seen dates persist between runs.
3. **deploy** — publishes `_site` with `actions/deploy-pages`.

## Try it locally

```sh
python3 web/build_static.py --out _site --db .cache/foresthome.sqlite3
python3 -m http.server 8090 --directory _site
```

Then open <http://localhost:8090>. Add `--skip-fetch` to rebuild from the existing database without contacting portals.

!!! danger "The Pages site is public"
    There is no password. Only the automatic sources are published — never Facebook groups or manual imports. Saved/hidden choices stay in each visitor's browser. Adding sources, importing and instant refresh are disabled there.

## Publishing this documentation too

The docs are plain MkDocs:

```sh
pip install -r requirements-docs.txt
mkdocs serve          # live preview at http://127.0.0.1:8000
mkdocs build --strict # static site into _docs_site/
```

The Pages workflow publishes it automatically: after building the app snapshot it runs `mkdocs build --site-dir _site/docs`, so the app stays at the site root and these docs appear under `/docs/` (for this repository: <https://xsession.github.io/erdo_otthon/docs/>). The test job also runs `mkdocs build --strict`, so a broken link or nav entry fails the check before anything is deployed.
