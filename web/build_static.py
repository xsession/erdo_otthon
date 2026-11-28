#!/usr/bin/env python3
"""Build a read-only static snapshot of the web app for GitHub Pages.

Fetches every enabled default source once, then writes the UI, the listing
state and per-listing police point maps into an output directory. Saved and
hidden listings are kept in the visitor's browser by static-bridge.js.

Usage: python3 web/build_static.py --out _site [--db path/to/foresthome.sqlite3]
"""
import argparse
import hashlib
import json
import os
import shutil
import sys
import time
from pathlib import Path

WEB_ROOT = Path(__file__).resolve().parent


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--out", required=True, help="output directory (replaced)")
    parser.add_argument("--db", help="SQLite database to reuse between runs, keeps first-seen dates")
    parser.add_argument("--skip-fetch", action="store_true", help="build from the existing database only")
    args = parser.parse_args()

    if args.db:
        os.environ["DATA_DIR"] = str(Path(args.db).resolve().parent)
    else:
        os.environ.setdefault("DATA_DIR", str(Path(args.out).resolve().parent / ".static-build-data"))
    sys.path.insert(0, str(WEB_ROOT))
    import server  # noqa: E402  (DATA_DIR must be set first)

    db_path = Path(args.db).resolve() if args.db else server.DB_PATH
    app = server.WebApp.__new__(server.WebApp)
    app.store = server.Store(db_path)
    app.catalog = server.Catalog()
    app.refresh_lock = server.threading.Lock()
    app.refreshing = False

    if not args.skip_fetch:
        app.refresh_lock.acquire()
        app.refreshing = True
        app._refresh_worker()  # synchronous; releases the lock itself, geocodes new addresses
    located = app.locate_listings()  # cheap re-run from the geocode cache; also covers --skip-fetch
    trust_levels = app.apply_trust()

    state = app.state()
    state["refreshing"] = False
    state["static"] = {"generatedAt": int(time.time() * 1000)}
    # The snapshot is public: personal choices and manual imports stay out of it.
    state["sources"] = [s for s in state["sources"] if s["type"] not in ("facebook", "manual")]
    public_ids = {s["id"] for s in state["sources"]}
    state["listings"] = [x for x in state["listings"] if x.get("sourceId") in public_ids]
    for item in state["listings"]:
        item["saved"] = False
        item["ignored"] = False

    out = Path(args.out).resolve()
    if out.exists():
        shutil.rmtree(out)
    shutil.copytree(WEB_ROOT / "assets", out)
    shutil.copyfile(WEB_ROOT / "static-bridge.js", out / "bridge.js")
    (out / ".nojekyll").write_text("")
    data = out / "data"
    crime = data / "crime"
    crime.mkdir(parents=True)
    (data / "state.json").write_text(json.dumps(state, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    maps = 0
    for item in state["listings"]:
        result = app.crime_map(item["url"])
        if not result.get("available"):
            continue
        name = hashlib.sha256(item["url"].encode("utf-8")).hexdigest()[:32]
        (crime / f"{name}.json").write_text(json.dumps(result, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        maps += 1

    print(f"Locations: {located}")
    print(f"Advertiser/photo checks: {trust_levels} · perceptual photo hash: {'on' if server.trust.Image else 'off (install Pillow)'}")
    ok = sum(1 for s in state["sources"] if str(s["status"]).startswith("OK"))
    print(f"Static site: {out} · {len(state['listings'])} listings · {maps} police maps · {ok}/{len(state['sources'])} sources OK")
    for s in state["sources"]:
        print(f"  {s['name']}: {s['status']}")
    app.store.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
