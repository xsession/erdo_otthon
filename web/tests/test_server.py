import json
import os
from pathlib import Path
import socket
import subprocess
import sys
import tempfile
import time
import unittest
from urllib.error import HTTPError
from urllib.request import Request, urlopen


ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "web"))
import server


class ListingTests(unittest.TestCase):
    def test_description_fields_and_neighborhood_are_extracted(self):
        item = server.normalize_listing({
            "url": "https://example.org/hirdetes/123",
            "title": "Kiadó ház Budapest III. kerület",
            "description": "Csillag-hegy, 61 m², 3 szoba, gázcirkó, klímás, bútorozott, tárolóval, terasszal, kertre néző.",
        })
        self.assertEqual(item["district"], "Budapest III. kerület")
        self.assertEqual(item["locationAddress"], "Budapest III. kerület, Csillag-hegy")
        self.assertEqual(item["locationPrecision"], "area")
        self.assertEqual(item["areaM2"], 61)
        self.assertEqual(item["rooms"], 3)
        self.assertEqual(item["heating"], "gas")
        self.assertTrue(item["airConditioning"])
        self.assertTrue(item["furnished"])
        self.assertTrue(item["storage"])
        self.assertTrue(item["terrace"])
        self.assertTrue(item["gardenView"])

    def test_koltozzbe_card_is_parsed_from_search_html(self):
        html = '''<div class="listing-card"><a href="/kiado-lakas/h123" title="Kiadó családi ház">
          <div class="item-type h2">195 E Ft</div><div class="listing-size">61 m²</div>
          <div class="listing-rooms">3 szoba</div><div class="item-price">Budapest, III. kerület, Csillaghegy</div>
          <p>Gázcirkó, klímás, terasz</p></a></div>'''
        rows = server.html_listings(html, "https://koltozzbe.hu/kiado-haz-alberlet-budapest", "koltozzbe")
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["priceHuf"], 195000)
        self.assertEqual(rows[0]["areaM2"], 61)
        self.assertEqual(rows[0]["rooms"], 3)
        self.assertEqual(rows[0]["locationPrecision"], "area")

    def test_ingatlan_com_card_keeps_price_and_area(self):
        html = '''<a class="listing-card" href="/ingatlan/hirdetes/123"><img alt="Kiadó lakás Budapest III. kerület">
          <span class="me-2">220 000 Ft/hó</span><div>Alapterület 65 m² · Szobák 3</div>
          <p>Csillaghegy, erkélyes lakás</p></a>'''
        rows = server.html_listings(html, "https://ingatlan.com/budapest/kiado", "portal")
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["priceHuf"], 220000)
        self.assertEqual(rows[0]["areaM2"], 65)
        self.assertEqual(rows[0]["rooms"], 3)
        self.assertEqual(rows[0]["locationPrecision"], "area")

    def test_json_feed_accepts_listing_array_and_description(self):
        feed = json.dumps({"items": [{
            "url": "https://example.org/flat/7", "title": "Kiadó lakás, XVI. kerület",
            "description": "Cinkotai-kiserdő mellett, 72 m², 3 szoba, távfűtés.",
        }]}).encode()
        rows = server.parse_feed(feed, "json", "https://feed.example/listings.json")
        self.assertEqual(rows[0]["forest"], "Cinkotai-kiserdő")
        self.assertEqual(rows[0]["heating"], "district")
        self.assertEqual(rows[0]["areaM2"], 72)

    def test_fetch_rejects_plain_http_before_network_access(self):
        with self.assertRaisesRegex(ValueError, "HTTPS"):
            server.validate_fetch_url("http://example.org/feed")


class PlaceParsingTests(unittest.TestCase):
    def parse(self, **raw):
        return server.normalize_listing({"url": "https://example.org/1", **raw})

    def test_portal_card_text_becomes_district_and_street(self):
        item = self.parse(district="Budapest IX. kerület Üllői út 230 000 Ft Kalkulált € ár: 622 € Alapterület: 50.00m 2")
        self.assertEqual(item["district"], "Budapest IX. kerület")
        self.assertEqual(item["locationAddress"], "Budapest IX. kerület, Üllői út")
        self.assertEqual(json.loads(item["geocodeQuery"])["street"], "Üllői út")

    def test_street_before_district_keeps_house_number(self):
        item = self.parse(district="Rákóczi út 49 Budapest, VIII. kerület")
        self.assertEqual(item["locationAddress"], "Budapest VIII. kerület, Rákóczi út 49")

    def test_town_outside_budapest_gets_its_area(self):
        item = self.parse(title="Kiadó Péceli családi ház", description="280 000 Ft/Hó Albérlet (ház) Pécel Alapterület: 50 m2")
        self.assertEqual(item["district"], "Pécel")
        self.assertEqual(item["locationPrecision"], "area")
        self.assertTrue(server.in_region(item["latitude"], item["longitude"]))

    def test_district_only_listing_uses_district_area(self):
        item = self.parse(title="Kiadó lakás", description="Albérlet (lakás) Budapest X. kerület, Kőbánya Alapterület: 50 m2")
        self.assertEqual(item["district"], "Budapest X. kerület")
        self.assertEqual(item["locationPrecision"], "area")
        self.assertIn("teljes kerület", item["locationLabel"])

    def test_arabic_district_numbers_are_recognised(self):
        self.assertEqual(server.canonical_district("17.kerület eladó"), "Budapest XVII. kerület")
        self.assertEqual(server.canonical_district("Vecsés, kertvárosi rész"), "")


class PersistenceAndCatalogTests(unittest.TestCase):
    def test_ignored_state_survives_upsert_and_can_be_restored(self):
        with tempfile.TemporaryDirectory() as temp:
            store = server.Store(Path(temp) / "state.sqlite3")
            source = next(s for s in store.sources() if s["type"] == "koltozzbe")
            listing = {"url": "https://example.org/flat/1", "title": "Csillaghegy", "description": "Budapest III. kerület"}
            store.upsert(source["id"], listing)
            store.set_ignored(listing["url"], True)
            store.upsert(source["id"], listing | {"description": "Frissült"})
            self.assertEqual(store.listing(listing["url"])["ignored"], 1)
            store.set_ignored(listing["url"], False)
            self.assertEqual(store.listing(listing["url"])["ignored"], 0)
            store.close()

    def test_crime_catalog_produces_monthly_series_and_map_points(self):
        catalog = server.Catalog(ROOT / "web" / "assets")
        recent = max(catalog.crimes, key=lambda row: row[2])
        summary = catalog.crime_summary(recent[0], recent[1])
        events = catalog.crime_events(recent[0], recent[1])
        self.assertTrue(summary["monthly"])
        self.assertGreaterEqual(summary["count"], 1)
        self.assertGreaterEqual(events["plotted"], 1)
        self.assertEqual(events["plotted"], len(events["events"]))


class HttpSmokeTests(unittest.TestCase):
    def test_server_serves_frontend_and_state_api_with_auth(self):
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        with tempfile.TemporaryDirectory() as temp:
            env = os.environ.copy()
            env.update({
                "DATA_DIR": str(Path(temp) / "data"), "PORT": str(port),
                "APP_PASSWORD": "test-password", "AUTO_REFRESH_ON_START": "false",
            })
            process = subprocess.Popen([sys.executable, str(ROOT / "web" / "server.py")], env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            try:
                base = f"http://127.0.0.1:{port}"
                auth = "Basic " + __import__("base64").b64encode(b"test:test-password").decode()
                request = Request(base + "/", headers={"Authorization": auth})
                for _ in range(80):
                    try:
                        with urlopen(request, timeout=1) as response:
                            page = response.read().decode()
                            self.assertIn('src="bridge.js"', page)
                        break
                    except OSError:
                        if process.poll() is not None:
                            self.fail("web server exited before becoming ready")
                        time.sleep(0.1)
                else:
                    self.fail("web server did not become ready")
                with urlopen(base + "/health", timeout=2) as response:
                    self.assertEqual(json.loads(response.read())["ok"], True)
                with self.assertRaises(HTTPError) as denied:
                    urlopen(base + "/api/state", timeout=2)
                self.assertEqual(denied.exception.code, 401)
                denied.exception.close()
                payload = {
                    "action": "addManual",
                    "raw": {
                        "url": "https://example.org/hirdetes/9",
                        "title": "Kiadó Csillaghegy",
                        "description": "Budapest III. kerület, 62 m², 3 szoba",
                    },
                }
                post = Request(
                    base + "/api/action", data=json.dumps(payload).encode(), method="POST",
                    headers={"Authorization": auth, "Content-Type": "application/json", "Origin": base},
                )
                with urlopen(post, timeout=3) as response:
                    self.assertTrue(json.loads(response.read())["ok"])
                state_request = Request(base + "/api/state", headers={"Authorization": auth})
                with urlopen(state_request, timeout=5) as response:
                    state = json.loads(response.read())
                self.assertEqual(len([s for s in state["sources"] if s["type"] not in ("manual", "facebook")]), len(server.DEFAULT_SOURCES))
                self.assertEqual(len(state["listings"]), 1)
                self.assertFalse(state["refreshing"])
            finally:
                process.terminate()
                process.wait(timeout=5)


if __name__ == "__main__":
    unittest.main()
