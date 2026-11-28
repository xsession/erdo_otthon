import sys
from pathlib import Path
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import trust  # noqa: E402


def jpeg(app1: bytes, pixels: bytes = b"") -> bytes:
    segment = b"\xff\xe1" + (len(app1) + 2).to_bytes(2, "big") + app1
    return b"\xff\xd8" + segment + b"\xff\xda\x00\x08" + pixels + b"\xff\xd9"


class PhotoScanTests(unittest.TestCase):
    def test_declared_ai_source_type_in_metadata_is_flagged(self):
        data = jpeg(b"http://ns.adobe.com/xap/1.0/\x00<Iptc4xmpExt:DigitalSourceType>http://cv.iptc.org/newscodes/digitalsourcetype/trainedAlgorithmicMedia</Iptc4xmpExt:DigitalSourceType>")
        flags = trust.scan_image(data)["flags"]
        self.assertTrue(any(f["level"] == "warning" for f in flags))

    def test_generator_names_inside_pixel_data_are_ignored(self):
        data = jpeg(b"Exif\x00\x00", pixels=b"random midjourney google imagen bytes")
        self.assertEqual(trust.scan_image(data)["flags"], [])

    def test_editor_is_informational(self):
        flags = trust.scan_image(jpeg(b"Exif\x00\x00Adobe Photoshop 25.12 (Windows)"))["flags"]
        self.assertEqual([f["level"] for f in flags], ["info"])


class DetailAndTrustTests(unittest.TestCase):
    def test_megveszlak_detail_type_and_photos(self):
        body = ('<li><span>Hirdető:</span><span>Magánszemély</span></li>'
                '<img src="/Uploads/4948059/bNf22Oe5.jpg"><img src="/Uploads/4948059/bNf22Oe5.jpg">')
        detail = trust.parse_detail(body, "https://megveszlak.hu/hirdetes/x-1", "megveszlak.hu")
        self.assertEqual(detail["type"], "private")
        self.assertEqual(detail["photos"], ["https://megveszlak.hu/Uploads/4948059/bNf22Oe5.jpg"])

    def test_photo_reused_at_another_location_is_a_warning(self):
        items = [{"url": "a", "district": "Budapest XI. kerület", "description": ""},
                 {"url": "b", "district": "Budapest IX. kerület", "description": ""}]
        details = {"a": {"checked_at": 1, "advertiser_key": "k1"}, "b": {"checked_at": 1, "advertiser_key": "k2"}}
        photos = {"a": [{"sha": "same", "dhash": "", "flags": []}], "b": [{"sha": "same", "dhash": "", "flags": []}]}
        result = trust.build_trust(items, details, photos)
        self.assertEqual(result["a"]["level"], "warning")

    def test_photo_shared_by_two_advertisers_at_same_place_is_caution(self):
        items = [{"url": "a", "district": "Budapest XI. kerület", "description": ""},
                 {"url": "b", "district": "Budapest XI. kerület", "description": ""}]
        details = {"a": {"checked_at": 1, "advertiser_key": "k1"}, "b": {"checked_at": 1, "advertiser_key": "k2"}}
        photos = {"a": [{"sha": "x", "dhash": "ff00", "flags": []}], "b": [{"sha": "y", "dhash": "ff01", "flags": []}]}
        self.assertEqual(trust.build_trust(items, details, photos)["a"]["level"], "caution")

    def test_agent_personal_name_is_not_published(self):
        items = [{"url": "a", "description": ""}, {"url": "b", "description": ""}]
        details = {"a": {"checked_at": 1, "advertiser_type": "agency", "agency_name": "Fekete Zoltán"},
                   "b": {"checked_at": 1, "advertiser_type": "agency", "agency_name": "Példa Ingatlan Kft."}}
        result = trust.build_trust(items, details, {})
        self.assertEqual(result["a"]["agencyName"], "")
        self.assertEqual(result["b"]["agencyName"], "Példa Ingatlan Kft.")
        self.assertEqual(trust.company_name("OTP Ingatlanpont - Minta Anna"), "OTP Ingatlanpont")

    def test_scam_phrase_and_clean_listing(self):
        items = [{"url": "a", "description": "Külföldön élek, a kauciót előre kérem átutalni, a kulcsot futárral küldöm."},
                 {"url": "b", "description": "Csendes, napos lakás, megtekintés egyeztetés után."}]
        details = {"a": {"checked_at": 1}, "b": {"checked_at": 1}}
        result = trust.build_trust(items, details, {})
        self.assertEqual(result["a"]["level"], "warning")
        self.assertGreaterEqual(len(result["a"]["signals"]), 2)
        self.assertEqual(result["b"]["level"], "ok")


if __name__ == "__main__":
    unittest.main()
