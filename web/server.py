#!/usr/bin/env python3
"""Small, dependency-free web backend for ErdőOtthon."""

from __future__ import annotations

import base64
import concurrent.futures
import datetime as dt
import gzip
import html
from html.parser import HTMLParser
import ipaddress
import json
import math
import mimetypes
import os
from pathlib import Path
import re
import socket
import sqlite3
import threading
import time
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, unquote, urljoin, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import trust


WEB_ROOT = Path(__file__).resolve().parent
ASSET_DIR = WEB_ROOT / "assets"
DATA_DIR = Path(os.environ.get("DATA_DIR", str(WEB_ROOT / "data"))).resolve()
DB_PATH = DATA_DIR / "foresthome.sqlite3"
PORT = int(os.environ.get("PORT", "8080"))
APP_PASSWORD = os.environ.get("APP_PASSWORD", "")
REFRESH_INTERVAL = max(900, int(os.environ.get("REFRESH_INTERVAL_SECONDS", "21600")))
AUTO_REFRESH = os.environ.get("AUTO_REFRESH_ON_START", "true").lower() not in ("0", "false", "no")
GEOCODER_URL = os.environ.get("GEOCODER_URL", "https://nominatim.openstreetmap.org/search")
GEOCODE_ENABLED = os.environ.get("GEOCODE", "true").lower() not in ("0", "false", "no")
GEOCODE_LIMIT = max(0, int(os.environ.get("GEOCODE_LIMIT_PER_REFRESH", "120")))
DETAIL_LIMIT = max(0, int(os.environ.get("DETAIL_LIMIT_PER_REFRESH", "80")))
PHOTOS_PER_LISTING = max(0, int(os.environ.get("PHOTOS_PER_LISTING", "6")))
DETAIL_RECHECK_MS = 7 * 86400 * 1000

DEFAULT_SOURCES = [
    ("Költözzbe · kiadó lakás", "https://koltozzbe.hu/kiado-lakas-alberlet-budapest?p2=250000&a1=60&r1=3", "koltozzbe"),
    ("Költözzbe · kiadó ház", "https://koltozzbe.hu/kiado-haz-alberlet-budapest?p2=250000&a1=60&r1=3", "koltozzbe"),
    ("Költözzbe · eladó lakás", "https://koltozzbe.hu/elado-lakas-budapest?p2=80000000&a1=60&r1=3", "koltozzbe"),
    ("ingatlan.com · Budapest kiadó", "https://ingatlan.com/budapest/kiado", "portal"),
    ("Zenga · Budapest kiadó", "https://www.zenga.hu/budapest+kiado+ingatlan", "portal"),
    ("Jófogás · Budapest ingatlan", "https://ingatlan.jofogas.hu/budapest/ingatlan?q=kiado", "portal"),
    ("megveszLAK · Budapest kiadó lakás", "https://megveszlak.hu/kiado-lakas-budapest", "portal"),
    ("Albérlet.hu · Budapest", "https://www.alberlet.hu/kiado_alberlet/budapest", "portal"),
    ("Otthontérkép · Budapest kiadó", "https://otthonterkep.hu/kiado+ingatlan/budapest", "portal"),
    ("Ingatlanok.hu · Budapest kiadó lakás", "https://ingatlanok.hu/kiado/lakas/budapest", "portal"),
    ("megveszLAK · Budapest albérlet 250 ezer alatt", "https://megveszlak.hu/alberlet-budapest-250ezerig", "portal"),
    ("megveszLAK · Budapest albérlet tulajdonostól", "https://megveszlak.hu/alberlet-budapest-maganszemelytol", "portal"),
    ("megveszLAK · Olcsó albérlet Budapest", "https://megveszlak.hu/olcso-alberlet-budapest", "portal"),
    ("megveszLAK · XVII. kerület albérlet", "https://megveszlak.hu/alberlet-budapest-xvii-kerulet", "portal"),
    ("megveszLAK · Vecsés albérlet", "https://megveszlak.hu/alberlet-vecses", "portal"),
    ("megveszLAK · Gyál albérlet", "https://megveszlak.hu/alberlet-gyal", "portal"),
    ("megveszLAK · Üllő albérlet", "https://megveszlak.hu/alberlet-ullo", "portal"),
    ("megveszLAK · Gyömrő albérlet", "https://megveszlak.hu/alberlet-gyomro", "portal"),
    ("megveszLAK · Monor albérlet", "https://megveszlak.hu/alberlet-monor", "portal"),
]

CATEGORIES = [
    "Egyéb közterületi bűncselekmény", "Tulajdon elleni szabálysértés",
    "Személy elleni erőszakos cselekmény", "Lopás", "Garázdaság, rendbontás",
    "Rongálás", "Lakásbetörés", "Betöréses lopás",
    "Gépkocsilopás / önkényes elvétel", "Rablás, kifosztás", "Gépkocsifeltörés",
]

NEIGHBORHOODS = {
    "csillaghegy": (47.5861629, 19.0507049, (47.5755704, 19.0252812, 47.6066859, 19.0728392)),
    "csillag-hegy": (47.5861629, 19.0507049, (47.5755704, 19.0252812, 47.6066859, 19.0728392)),
}

FORESTS = ("Farkas-erdő", "Péterhalmi-erdő", "Kamaraerdő", "Cinkotai-kiserdő", "Naplás-tó", "Hűvösvölgy")
HEATING = {
    "gas": ("gáz", "konvektor", "cirkó"),
    "district": ("távfűtés",),
    "electric": ("elektromos fűtés", "villanyfűtés"),
    "heatpump": ("hőszivattyú",),
}


def now_ms() -> int:
    return int(time.time() * 1000)


def clean_text(value: object, limit: int = 8000) -> str:
    if value is None:
        return ""
    if isinstance(value, (dict, list)):
        value = json.dumps(value, ensure_ascii=False)
    value = re.sub(r"(?is)<(script|style)\b[^>]*>.*?</\1\s*>", " ", str(value))
    text = html.unescape(re.sub(r"(?is)<[^>]*>", " ", value))
    return re.sub(r"\s+", " ", text).strip()[:limit]


def number(value: object) -> float | None:
    if isinstance(value, bool) or value is None:
        return None
    if isinstance(value, (int, float)):
        return float(value)
    match = re.search(r"(?<![\w])(\d{1,4}(?:[,.]\d+)?)", str(value).replace("\u00a0", " "))
    if not match:
        return None
    try:
        return float(match.group(1).replace(",", "."))
    except ValueError:
        return None


def parse_price(value: object) -> int | None:
    if isinstance(value, bool) or value is None:
        return None
    if isinstance(value, (int, float)):
        return int(value) if value > 0 else None
    text = clean_text(value).lower().replace("\u00a0", " ")
    match = re.search(r"(\d[\d\s.,]*)\s*(millió|millió|m\s*ft|mft|ezer|e\s*ft|eft|ft)", text)
    if not match:
        return None
    digits = re.sub(r"\s+", "", match.group(1))
    unit = match.group(2)
    try:
        if "millió" in unit or unit.startswith("m"):
            parsed = float(digits.replace(",", ".")) * 1_000_000
        elif unit == "ft":
            parsed = float(re.sub(r"[.,]", "", digits))
        else:
            parsed = float(digits.replace(".", "").replace(",", ".")) * 1_000
        return int(round(parsed)) if parsed > 0 else None
    except ValueError:
        return None


def explicit_feature(text: str, positive: tuple[str, ...], negative: tuple[str, ...]) -> bool | None:
    low = text.casefold()
    if any(term in low for term in negative):
        return False
    if any(term in low for term in positive):
        return True
    return None


def heating_from_text(text: str) -> str | None:
    low = text.casefold()
    for key, terms in HEATING.items():
        if any(term in low for term in terms):
            return key
    return None


FACEBOOK_HOSTS = ("facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com")
_SEARCH_POST = re.compile(
    r"(?iu)^\W*(?:sziasztok|hello|helló|üdv\w*|jó napot)?[\s!,.]*(?:[\w-]+\s+){0,6}?"
    r"(?:keres(?:ek|ünk|ünk|nék|nénk)|szeretnék\s+(?:bérelni|kibérelni)|albérletet\s+keres)")


def parse_post_price(text: str) -> int | None:
    """Monthly rent or asking price from free-form post text (Facebook wording included)."""
    text = clean_text(text).casefold().replace("\u00a0", " ")
    patterns = [
        (r"(?:ár|bérleti díj|díj|price)\s*:?\s*(\d{2,3})\s*(?:e|k|ezer)\b", 1_000),
        (r"\b(\d{2,3})\s*(?:e|k|ezer)\s*(?:ft|huf)?\s*(?:/|per\s*)?\s*(?:hó|hónap|havonta|month)", 1_000),
        (r"\b(\d{2,3}[ .]\d{3})\s*(?:ft|huf)?\s*(?:/|per\s*)?\s*(?:hó|hónap|havonta|month)", 1),
    ]
    for pattern, factor in patterns:
        match = re.search(pattern, text)
        if match:
            value = int(re.sub(r"[ .]", "", match.group(1))) * factor
            if 20_000 <= value <= 3_000_000:
                return value
    return parse_price(text)


def normalize_listing(raw: dict, source_url: str = "") -> dict:
    item = dict(raw)
    url = str(item.get("url") or item.get("link") or "").strip()
    parsed_url = urlsplit(url)
    if parsed_url.scheme not in ("http", "https") or not parsed_url.hostname or parsed_url.username or parsed_url.password:
        raise ValueError("A hirdetéshez érvényes HTTP(S) URL szükséges.")

    title = clean_text(item.get("title") or item.get("name") or "Hirdetés", 500)
    description = clean_text(item.get("description") or item.get("summary") or item.get("snippet") or "")
    location_address = clean_text(item.get("locationAddress") or item.get("address"), 500)
    combined = " ".join((title, clean_text(item.get("district")), description, location_address, clean_text(item.get("locationLabel"))))
    district = clean_text(item.get("district"), 120)
    if not district:
        district_match = re.search(r"(?iu)Budapest\s*,?\s*((?:[IVXLCDM]{1,5}|[0-9]{1,2})\.?\s*ker(?:ület)?\.?)", combined)
        if district_match:
            district = "Budapest " + district_match.group(1).strip()
    neighborhood = re.search(
        r"(?iu)(Csillag-?hegy|Csillagtelep(?:en)?|Békásmegyer|Római(?:\s|-)?fürdő|Kaszásdűlő|Óbuda|Vérhalm(?:on)?|Újlipótváros|Gazdagrét|Kelenföld|Albertfalva|Hűvösvölgy|Pesthidegkút|Cinkota|Mátyásföld|Rákoskeresztúr|Rákosliget|Rákoscsaba|Rákoshegy|Rákoskert|Angyalföld|Zugló|Kispest|Pesterzsébet|Soroksár)",
        combined,
    )
    if not district and neighborhood:
        name = neighborhood.group(1).casefold().replace("-", "")
        if name in ("csillaghegy", "csillagtelepen", "békásmegyer", "rómaifürdő", "kaszásdűlő", "óbuda"):
            district = "Budapest III. kerület"
        elif name in ("cinkota", "mátyásföld"):
            district = "Budapest XVI. kerület"
        elif name in ("gazdagrét", "kelenföld", "albertfalva"):
            district = "Budapest XI. kerület"
        elif name in ("rákoskeresztúr", "rákosliget", "rákoscsaba", "rákoshegy", "rákoskert"):
            district = "Budapest XVII. kerület"
    if not location_address and neighborhood:
        normalized_neighborhood = re.sub(r"(?iu)^(Csillagtelep)en$", r"\1", neighborhood.group(1))
        location_address = f"{district or 'Budapest'}, {normalized_neighborhood}"

    kind = str(item.get("kind") or "").lower()
    if kind not in ("rent", "sale"):
        kind = "sale" if re.search(r"(?iu)eladó|elad[oó]", source_url + " " + combined) else "rent"
    price = parse_price(item.get("priceHuf", item.get("price")))
    if price is None:
        price = parse_price(combined)
    area = number(item.get("areaM2", item.get("area")))
    if area is None:
        match = re.search(r"(?iu)(?<![\w])(\d{1,4}(?:[,.]\d+)?)\s*m\s*(?:2|²|négyzetméter)", combined)
        area = number(match.group(1)) if match else None
    rooms = number(item.get("rooms"))
    if rooms is None:
        match = re.search(r"(?iu)(\d+(?:[,.]\d+)?)\s*(?:\+\s*(\d+)\s*f(?:él|el)\s*)?szob", combined)
        if match:
            rooms = number(match.group(1)) + (0.5 * int(match.group(2)) if match.group(2) else 0)

    result = {
        "url": url, "title": title, "district": district, "kind": kind,
        "priceHuf": price, "areaM2": area, "rooms": rooms,
        "forest": clean_text(item.get("forest"), 120),
        "forestWalkMinutes": number(item.get("forestWalkMinutes")),
        "forestEvidence": clean_text(item.get("forestEvidence"), 500),
        "activeVerifiedAt": clean_text(item.get("activeVerifiedAt"), 80),
        "description": description, "locationAddress": location_address,
        "locationLabel": clean_text(item.get("locationLabel"), 200),
        "locationPrecision": clean_text(item.get("locationPrecision"), 40),
        "locationBounds": clean_text(item.get("locationBounds"), 100),
        "heating": item.get("heating") if item.get("heating") in ("gas", "district", "electric", "heatpump", "other") else heating_from_text(combined),
    }
    if not result["forest"]:
        forest = re.search(r"(?iu)(Farkas-erdő|Péterhalmi-erdő|Kamaraerdő|Cinkotai-kiserdő|Hűvösvölgy|Naplás-tó)", combined)
        if forest:
            result["forest"] = forest.group(1)
    features = {
        "airConditioning": (("klímával", "klímás", "légkondicionált"), ("klíma nélkül", "nincs klíma", "klíma nélküli")),
        "furnished": (("bútorozott", "bútorozva"), ("bútorozatlan", "bútor nélkül", "nem bútorozott")),
        "storage": (("saját tároló", "tárolóval", "tároló tartozik"), ("nincs tároló", "tároló nélkül")),
        "terrace": (("terasszal", "teraszos", "erkélyes", "erkéllyel"), ("nincs erkély", "nincs terasz", "erkély nélkül", "terasz nélkül")),
        "gardenView": (("kertre néző", "kertre néz"), ("nem kertre néző", "nem kertre néz")),
    }
    for key, (yes, no) in features.items():
        value = item.get(key)
        result[key] = value if isinstance(value, bool) else explicit_feature(combined, yes, no)

    try:
        lat, lon = float(item.get("latitude")), float(item.get("longitude"))
    except (TypeError, ValueError):
        lat = lon = None
    if lat is not None and lon is not None and in_region(lat, lon):
        result["latitude"], result["longitude"] = lat, lon
    else:
        result["latitude"] = result["longitude"] = None
    resolve_place(result)
    if result["latitude"] is None:
        apply_neighborhood_location(result)
    if result["latitude"] is None:
        apply_area_location(result)
    return result


def apply_neighborhood_location(item: dict) -> None:
    """Use a marked area center only for a known named Budapest neighborhood."""
    if item.get("latitude") is not None and item.get("longitude") is not None:
        return
    address = clean_text(item.get("locationAddress") or "")
    key = re.sub(r"\s+", "", address.casefold().replace("budapest", "").replace("iii.kerület,", "").replace("iii.kerület", ""))
    for name, (lat, lon, bounds) in NEIGHBORHOODS.items():
        if name in key:
            item["latitude"], item["longitude"] = lat, lon
            item["locationBounds"] = ",".join(str(x) for x in bounds)
            item["locationPrecision"] = "area"
            item["locationLabel"] = "Csillaghegy városrész · közelítő terület"
            return


REGION_BOX = (47.15, 18.6, 47.85, 19.75)  # Budapest and its agglomeration
DATA_BOX = (47.3, 18.8, 47.7, 19.4)  # extent of the bundled police / BKK / OSM snapshots
ROMAN = ("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV",
         "XV", "XVI", "XVII", "XVIII", "XIX", "XX", "XXI", "XXII", "XXIII")
STREET_TYPES = ("utca", "út", "útja", "tér", "tere", "körút", "sétány", "köz", "sor", "dűlő", "lépcső",
                "fasor", "rakpart", "park", "liget", "lakótelep", "határút", "udvar", "árok")
_DISTRICT_RE = re.compile(
    r"(?u)(?:[Bb]udapest\s*,?\s*(?P<a>[IVXL]{1,5})(?![\w])\.?(?:\s*[Kk]er(?:ület|\.)?(?![\w]))?"
    r"|(?<![\w.])(?P<b>[IVXL]{1,5}|\d{1,2})\.\s*[Kk]er(?:ület|\.)?(?![\w])"
    r"|(?<![\w.])(?P<c>\d{1,2})\s+[Kk]erület(?![\w]))")
_STREET_RE = re.compile(
    r"(?u)(?<![\w-])(?P<name>[A-ZÁÉÍÓÖŐÚÜŰ][^\W\d_][\w.'-]*(?:[ \t]+[^\W\d_][\w.'-]*){0,3}?)[ \t]+"
    r"(?P<type>" + "|".join(sorted(STREET_TYPES, key=len, reverse=True)) + r")(?![\w])"
    r"(?:[ \t]+(?P<num>\d{1,3}(?:/?[a-zA-Z])?)(?![\d.,]|[ \t]*\d|[ \t]*(?:m\b|m2|m²|Ft|szob|E\b|M\b|%|nm)))?")
_STREET_STOP = {"budapest", "kiadó", "eladó", "lakás", "ház", "albérlet", "házrész", "ingatlan", "ker", "kerület"}


def in_region(lat: float, lon: float) -> bool:
    return REGION_BOX[0] <= lat <= REGION_BOX[2] and REGION_BOX[1] <= lon <= REGION_BOX[3]


def in_data_box(lat: float, lon: float) -> bool:
    return DATA_BOX[0] <= lat <= DATA_BOX[2] and DATA_BOX[1] <= lon <= DATA_BOX[3]


def _load_places(path: Path = WEB_ROOT / "places.tsv") -> dict:
    places = {}
    try:
        for line in path.read_text(encoding="utf-8").splitlines():
            if not line or line.startswith("#"):
                continue
            kind, name, lat, lon, bounds = line.split("\t")[:5]
            places[name] = {"kind": kind, "name": name, "latitude": float(lat), "longitude": float(lon),
                            "bounds": tuple(float(x) for x in bounds.split(","))}
    except OSError:
        pass
    return places


PLACES = _load_places()
_TOWN_RE = re.compile(
    r"(?u)(?<![\w-])(" + "|".join(re.escape(n) for n in sorted((n for n, p in PLACES.items() if p["kind"] == "town"), key=len, reverse=True)) + r")"
    # Locative suffixes ("Vecsésen", "Gyálon", "Monorra"); not the adjective "-i" ("Üllői út" is a Budapest street).
    r"(?:en|on|ön|n|ban|ben|ba|be|ra|re|ról|ről|hoz|hez|höz|tól|től|ból|ből|nál|nél|ig)?(?![\w-])"
) if PLACES else None


def canonical_district(text: str) -> str:
    for match in _DISTRICT_RE.finditer(text or ""):
        token = match.group("a") or match.group("b") or match.group("c") or ""
        if token.isdigit():
            token = ROMAN[int(token) - 1] if 1 <= int(token) <= 23 else ""
        if token in ROMAN:
            return f"Budapest {token}. kerület"
    return ""


def find_town(text: str) -> str:
    if not _TOWN_RE:
        return ""
    match = _TOWN_RE.search(text or "")
    return match.group(1) if match else ""


def find_street(text: str) -> str:
    cleaned = _DISTRICT_RE.sub(" | ", text or "")
    for match in _STREET_RE.finditer(cleaned):
        words = match.group("name").split()
        while words and (words[0].casefold().strip(".,") in _STREET_STOP or words[0].casefold() in ("a", "az")):
            words = words[1:]
        if not words or words[0][0].islower():
            continue
        street = " ".join(words + [match.group("type")])
        if match.group("num"):
            street += " " + match.group("num")
        return street
    return ""


def resolve_place(item: dict) -> None:
    """Derive a clean district or town, an optional street, and a geocoding query."""
    head = " | ".join(clean_text(item.get(key), 600) for key in ("district", "locationAddress", "title"))
    body = clean_text(item.get("description"), 600)
    district = canonical_district(head) or canonical_district(body)
    town = "" if district else (find_town(head) or find_town(body))
    place = district or town
    if not place:
        return
    item["district"] = place
    street = ""
    for text in (clean_text(item.get("locationAddress"), 300), clean_text(item.get("district"), 300), head, body[:300]):
        street = find_street(text)
        if street:
            break
    if street:
        item["locationAddress"] = f"{place}, {street}"
        item["geocodeQuery"] = json.dumps({"street": street, "city": "Budapest" if district else town, "place": place}, ensure_ascii=False)
    else:
        # Keep a short "district, neighbourhood" address; drop card text that leaked into it.
        current = re.split(r"(?iu)\s(?:Alapterület|Méret|Telekterület|Szob[aá]|[0-9][0-9 ]*Ft)\b", clean_text(item.get("locationAddress"), 300))[0].strip(" ,|")
        keep = current and len(current) <= 60 and canonical_district(current) == district and (not town or town in current)
        item["locationAddress"] = current if keep else place


def apply_area_location(item: dict) -> None:
    """Fall back to the bundled OSM area of the listing's Budapest district or nearby town."""
    if item.get("latitude") is not None:
        return
    place = PLACES.get(item.get("district") or "")
    if not place:
        return
    item["latitude"], item["longitude"] = place["latitude"], place["longitude"]
    item["locationBounds"] = ",".join(str(x) for x in place["bounds"])
    item["locationPrecision"] = "area"
    kind = "kerület" if place["kind"] == "district" else "település"
    item["locationLabel"] = f"{place['name']} · teljes {kind} (közelítő terület, a pontos cím nem ismert)"


_GEOCODE_LOCK = threading.Lock()
_LAST_GEOCODE = [0.0]


def geocode_street(query: dict) -> tuple[float, float] | None:
    """One OSM Nominatim lookup, at most one request per second, validated against the area."""
    place = query.get("place", "")
    params = {"q": f"{query['street']}, {place if place.startswith('Budapest') else query['city']}, Magyarország",
              "format": "jsonv2", "limit": "5", "countrycodes": "hu"}
    from urllib.parse import urlencode
    request = Request(GEOCODER_URL + "?" + urlencode(params), headers={
        "User-Agent": "ErdoOtthon-Web/0.17.0 (+public listing aggregator)", "Accept-Language": "hu",
    })
    with _GEOCODE_LOCK:
        wait = 1.1 - (time.monotonic() - _LAST_GEOCODE[0])
        if wait > 0:
            time.sleep(wait)
        try:
            with build_opener().open(request, timeout=20) as response:
                rows = json.loads(response.read(500_000).decode("utf-8"))
        finally:
            _LAST_GEOCODE[0] = time.monotonic()
    area = PLACES.get(place)
    for row in rows if isinstance(rows, list) else []:
        lat, lon = float(row["lat"]), float(row["lon"])
        if not in_region(lat, lon):
            continue
        if area:
            south, west, north, east = area["bounds"]
            if not (south - 0.005 <= lat <= north + 0.005 and west - 0.005 <= lon <= east + 0.005):
                continue  # same street name in another district or town
        return lat, lon
    return None


def apply_geocode(item: dict, point: tuple[float, float], query: dict) -> None:
    item["latitude"], item["longitude"] = point
    item["locationBounds"] = ""
    exact = bool(re.search(r"\d", query["street"]))
    item["locationPrecision"] = "point" if exact else "street"
    item["locationLabel"] = (f"{query['place']}, {query['street']} · "
                             + ("házszám alapján becsült pont (OSM Nominatim)" if exact else "utca alapján becsült pont, a házszám nem ismert (OSM Nominatim)"))


class AnchorCollector(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.anchors = []
        self.current = None

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag.lower() == "a":
            if self.current:
                self.anchors.append(self.current)
            self.current = {"href": attrs.get("href", ""), "title": attrs.get("title", ""), "text": []}
        elif self.current and tag.lower() in ("img", "area"):
            alt = attrs.get("alt") or attrs.get("title") or ""
            if alt:
                self.current["text"].append(alt)

    def handle_data(self, data):
        if self.current is not None:
            self.current["text"].append(data)

    def handle_endtag(self, tag):
        if tag.lower() == "a" and self.current is not None:
            self.anchors.append(self.current)
            self.current = None

    def finish(self):
        if self.current:
            self.anchors.append(self.current)
            self.current = None


def _tag_value(block: str, pattern: str) -> str:
    match = re.search(pattern, block, re.I | re.S)
    return match.group(1) if match else ""


def _class_value(block: str, class_name: str) -> str:
    pattern = rf"(?is)<([a-z][a-z0-9]*)\b[^>]*class=[\"'][^\"']*\b{re.escape(class_name)}\b[^\"']*[\"'][^>]*>(.*?)</\1\s*>"
    match = re.search(pattern, block)
    return match.group(2) if match else ""


def _portal_apex(host: str) -> str:
    host = host.lower().rstrip(".")
    return next((apex for apex in ("ingatlan.com", "zenga.hu", "jofogas.hu", "megveszlak.hu", "alberlet.hu", "otthonterkep.hu", "ingatlanok.hu", "koltozzbe.hu") if host == apex or host.endswith("." + apex)), "")


def _attr_value(tag: str, name: str) -> str:
    return _tag_value(tag, rf"\b{re.escape(name)}\s*=\s*[\"']([^\"']*)[\"']")


def _server_rendered_cards(body: str, page_url: str) -> list[dict]:
    host = urlsplit(page_url).hostname or ""
    apex = _portal_apex(host)
    patterns = {
        "ingatlan.com": (r"(?is)<a\b[^>]*class=[\"'][^\"']*\blisting-card\b[^\"']*[\"'][^>]*>", True),
        "megveszlak.hu": (r"(?is)<a\b[^>]*class=[\"'][^\"']*\bhirdetesopen\b[^\"']*[\"'][^>]*>", True),
        "alberlet.hu": (r"(?is)<div\s+class=[\"']advert[\"'][^>]*>", False),
        "otthonterkep.hu": (r"(?is)<div\b[^>]*class=[\"'][^\"']*\bcard\s+property\b[^\"']*[\"'][^>]*>", False),
        "ingatlanok.hu": (r"(?is)<div\b[^>]*class=[\"'][^\"']*\bestate-list-item\b[^\"']*[\"'][^>]*>", False),
        "zenga.hu": (r"(?is)<(?:article|div)\b[^>]*class=[\"'][^\"']*(?:advert|listing|property|result)[^\"']*[\"'][^>]*>", False),
        "jofogas.hu": (r"(?is)<(?:article|li|div)\b[^>]*class=[\"'][^\"']*(?:ad-list-item|listing-item|listing|item)[^\"']*[\"'][^>]*>", False),
    }
    spec = patterns.get(apex)
    if not spec:
        return []
    start_pattern, anchor_cards = spec
    starts = list(re.finditer(start_pattern, body))
    if not starts:
        return []
    sale = bool(re.search(r"(?iu)elad[oó]", page_url))
    output, seen = [], set()
    for index, start in enumerate(starts):
        if anchor_cards:
            close = re.search(r"(?i)</a\s*>", body[start.end():start.start() + 30000])
            end = start.end() + close.end() if close else min(len(body), start.start() + 20000)
        else:
            next_start = starts[index + 1].start() if index + 1 < len(starts) else len(body)
            end = min(next_start, start.start() + (30000 if apex == "otthonterkep.hu" else 25000))
        block = body[start.start():end]
        tag_end = body.find(">", start.start(), start.start() + 1000)
        start_tag = body[start.start():tag_end + 1] if tag_end >= 0 else ""
        anchor = re.search(r"(?is)<a\b[^>]*>", block)
        anchor_tag = anchor.group(0) if anchor else ""
        href = _attr_value(start_tag, "href") or _attr_value(start_tag, "data-original-url") or _attr_value(anchor_tag, "href")
        if not href:
            href = _tag_value(block, r"(?is)location\.href\s*=\s*[\"']([^\"']+)[\"']")
        link = urljoin(page_url, html.unescape(href).replace("&amp;", "&")) if href else ""
        target = urlsplit(link)
        if link in seen or target.scheme != "https" or _portal_apex(target.hostname or "") != apex:
            continue
        text = clean_text(block, 8000)
        title = (_attr_value(anchor_tag, "title") or _tag_value(block, r"(?is)<img\b[^>]*alt=[\"']([^\"']+)[\"']")
                 or clean_text(_class_value(block, "hirdetes_item_cim"))
                 or clean_text(_class_value(block, "card-header-link"))
                 or _tag_value(block, r"(?is)<h[1-6]\b[^>]*>(.*?)</h[1-6]\s*>"))
        if not title:
            title_match = re.search(r"(?iu)(Kiadó|Eladó)\s+(?:lakás|ház|ingatlan)[^.:|]{0,100}", text)
            title = title_match.group(0) if title_match else text[:180]
        price_text = (_class_value(block, {"ingatlan.com": "me-2", "megveszlak.hu": "hirdetes_item_ar", "alberlet.hu": "price", "otthonterkep.hu": "fw-price", "ingatlanok.hu": "fp_price"}.get(apex, "")) if apex in ("ingatlan.com", "megveszlak.hu", "alberlet.hu", "otthonterkep.hu", "ingatlanok.hu") else "")
        if not price_text:
            price_text = _tag_value(text, r"(?iu)([0-9][0-9\s.,]*\s*(?:millió|[EM]\s*)?Ft\s*(?:/\s*hó|/\s*ho)?)")
        area_text = _tag_value(text, r"(?iu)(?:Alapterület|Méret)\s*:?[\s]+([0-9]+(?:[,.][0-9]+)?)\s*m")
        if not area_text:
            area_text = _tag_value(text, r"(?iu)([0-9]+(?:[,.][0-9]+)?)\s*m\s*(?:2|²)")
        room_text = _tag_value(text, r"(?iu)(?:Szobák|Szobaszám|Szobaszám)\s*:?\s*([0-9]+(?:[,.][0-9]+)?(?:\s*\+\s*[0-9]+\s*f(?:él|el))?)")
        if not room_text:
            room_text = _tag_value(text, r"(?iu)([0-9]+(?:[,.][0-9]+)?)\s*szoba")
        address = clean_text(_class_value(block, "address"))
        if not address:
            address_match = re.search(r"(?iu)(Budapest\s*,?\s*(?:[IVXLCDM]{1,5}|[0-9]{1,2})\.?\s*ker(?:ület)?[^;|]*)", text)
            address = address_match.group(1) if address_match else ""
        try:
            item = normalize_listing({
                "url": link, "title": title, "district": address,
                "kind": "sale" if sale else "rent", "price": price_text,
                "area": area_text, "rooms": room_text, "description": text,
            }, page_url)
        except ValueError:
            continue
        seen.add(link)
        output.append(item)
        if len(output) >= 100:
            break
    return output


def _koltozzbe_listings(body: str, page_url: str) -> list[dict]:
    output = []
    sale = "/elado-" in page_url.casefold()
    cards = re.compile(r"(?is)<div\s+class=[\"'][^\"']*\blisting-card\b[^\"']*[\"'][^>]*>(.*?)</a>")
    for match in cards.finditer(body):
        block = match.group(1)
        href = _tag_value(block, r"<a\s+href=[\"']([^\"']+)")
        if not href.startswith("/") or href.startswith("//") or "/h" not in href:
            continue
        price_text = _tag_value(block, r"<div\s+class=[\"']item-type\s+h2[\"'][^>]*>\s*([0-9\s,.]+\s*[EM]\s*Ft)")
        if not price_text:
            continue
        title = _tag_value(block, r"<a\s+href=[\"'][^\"']+[\"'][^>]*title=[\"']([^\"']+)")
        if not title:
            title = clean_text(_class_value(block, "item-type"), 240)
        title = title or ("Eladó ingatlan" if sale else "Kiadó ingatlan")
        area = number(_tag_value(block, r"class=[\"']listing-size[^\"']*[\"'][^>]*>\s*([0-9,.]+)"))
        rooms = clean_text(_class_value(block, "listing-rooms"), 80)
        room_match = re.search(r"(?iu)(\d+(?:[,.]\d+)?)\s*(?:\+\s*(\d+)\s*f(?:él|el))?", rooms)
        room_count = number(room_match.group(1)) + (0.5 * int(room_match.group(2)) if room_match and room_match.group(2) else 0) if room_match else None
        price = parse_price(price_text)
        if (area is not None and area < 60) or (room_count is not None and room_count < 2.5) or (not sale and price is not None and price > 250000):
            continue
        snippet = clean_text(_tag_value(block, r"<p\b[^>]*>(.*?)</p>"))
        location = clean_text(_class_value(block, "item-price"))
        description = " · ".join(x for x in (location, snippet) if x)
        district = _tag_value(location, r"(?iu)(Budapest,?\s*[IVXLCDM]+\.\s*kerület)")
        try:
            output.append(normalize_listing({
                "url": urljoin("https://koltozzbe.hu", href), "title": title,
                "district": district, "kind": "sale" if sale else "rent", "price": price,
                "area": area, "rooms": room_count, "description": description,
            }, page_url))
        except ValueError:
            continue
        if len(output) >= 100:
            break
    if not output:
        raise ValueError("A Költözzbe-válaszban nem találtam feldolgozható hirdetési kártyát.")
    return output


def html_listings(body: str, page_url: str, source_type: str) -> list[dict]:
    if source_type == "koltozzbe":
        return _koltozzbe_listings(body, page_url)
    portal_rows = _server_rendered_cards(body, page_url) if source_type == "portal" else []
    if portal_rows:
        return portal_rows
    parser = AnchorCollector()
    parser.feed(body)
    parser.finish()
    page = urlsplit(page_url)
    sale = bool(re.search(r"(?iu)elad[oó]", page_url))
    seen = set()
    items = []
    for anchor in parser.anchors:
        href = html.unescape(anchor["href"].strip())
        if not href or href.startswith(("#", "mailto:", "javascript:")):
            continue
        link = urljoin(page_url, href)
        target = urlsplit(link)
        if target.scheme != "https" or _portal_apex(target.hostname or "") != _portal_apex(page.hostname or ""):
            continue
        path = target.path.casefold()
        candidate = bool(re.search(r"(?:ingatlan|hirdetes|hirdet[eé]s|advert|property|listing|alberlet)", path))
        candidate = candidate or bool(re.search(r"/h\d+(?:/|$)", path))
        candidate = candidate or bool(re.search(r"/\d{6,}(?:/|$)", path))
        if not candidate or link in seen:
            continue
        text = clean_text(" ".join([anchor.get("title", ""), *anchor["text"]]), 3000)
        if len(text) < 6:
            continue
        seen.add(link)
        item = normalize_listing({
            "url": link, "title": text[:240], "description": text,
            "kind": "sale" if sale else "rent",
        }, page_url)
        if not item["district"]:
            district_match = re.search(r"(?iu)budapest\s*,?\s*(?:[IVXLCDM]+|[0-9]{1,2})\.?\s*ker", text)
            if district_match:
                item["district"] = clean_text(district_match.group(0), 100)
        items.append(item)
        if len(items) >= 100:
            break
    if not items:
        if "zenga.hu" in page.hostname and re.search(r"(?i)<app-root|runtime\.[\w.-]+\.js", body[:40000]):
            raise ValueError("A Zenga kereső JavaScriptes alkalmazásvázat adott vissza, hirdetéskártyák nélkül.")
        raise ValueError("A portál válaszában nem találtam feldolgozható nyilvános hirdetéskártyát.")
    return items


def parse_feed(body: bytes, feed_type: str, source_url: str) -> list[dict]:
    if feed_type == "json":
        root = json.loads(body.decode("utf-8-sig"))
        if isinstance(root, list):
            rows = root
        elif isinstance(root, dict):
            rows = root.get("listings", root.get("items"))
        else:
            rows = None
        if not isinstance(rows, list):
            raise ValueError("A JSON feed listings vagy items tömböt vár.")
        return [normalize_listing(row, source_url) for row in rows if isinstance(row, dict)][:500]
    if feed_type in ("portal", "koltozzbe"):
        return html_listings(body.decode("utf-8", "replace"), source_url, feed_type)
    text = body.decode("utf-8-sig", "replace")
    if re.search(r"(?is)<!DOCTYPE|<!ENTITY", text):
        raise ValueError("Az XML feed DTD/entity deklarációt tartalmaz, ezért elutasítottam.")
    import xml.etree.ElementTree as ET
    root = ET.fromstring(text)
    nodes = root.findall(".//item")
    if not nodes:
        nodes = root.findall(".//{*}entry")
    rows = []
    for node in nodes[:500]:
        def tag_text(name):
            found = node.find(name)
            if found is None:
                found = node.find("{*}" + name)
            return clean_text(found.text if found is not None else "")
        link = tag_text("link")
        if not link:
            found = node.find("link")
            if found is None:
                found = node.find("{*}link")
            link = found.attrib.get("href", "") if found is not None else ""
        rows.append(normalize_listing({
            "url": link, "title": tag_text("title"),
            "description": tag_text("description") or tag_text("summary"),
        }, source_url))
    if not rows:
        raise ValueError("Az RSS/Atom feedben nem találtam item/entry elemet.")
    return rows


def validate_fetch_url(value: str) -> None:
    parsed = urlsplit(value)
    if parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password:
        raise ValueError("Csak hitelesített HTTPS forrás engedélyezett.")
    if parsed.port not in (None, 443):
        raise ValueError("A feed csak a szabványos HTTPS porton kérhető le.")
    host = parsed.hostname.rstrip(".").lower()
    if host in ("localhost",) or host.endswith(".localhost") or host.endswith(".local"):
        raise ValueError("Helyi hálózati forrás nem engedélyezett.")
    try:
        addresses = {entry[4][0] for entry in socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)}
    except OSError as exc:
        raise ValueError("A forrás kiszolgálóneve nem oldható fel.") from exc
    if not addresses or any(not ipaddress.ip_address(address).is_global for address in addresses):
        raise ValueError("A feed címe nem nyilvános kiszolgálóra mutat.")


class SafeHTTPSRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        validate_fetch_url(newurl)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def fetch_bytes(url: str, limit: int, accept: str = "*/*") -> bytes:
    """HTTPS GET with the same public-host checks as feeds; raises ValueError on failure."""
    validate_fetch_url(url)
    request = Request(url, headers={"User-Agent": "ErdoOtthon-Web/0.17.0 (+public listing aggregator)", "Accept": accept})
    try:
        with build_opener(SafeHTTPSRedirect()).open(request, timeout=20) as response:
            body = response.read(limit + 1)
    except HTTPError as exc:
        raise ValueError(f"HTTP {exc.code}") from exc
    except URLError as exc:
        raise ValueError("Nem érhető el: " + clean_text(exc.reason, 120)) from exc
    if len(body) > limit:
        raise ValueError("Túl nagy válasz.")
    return body


def fetch_source(source: dict) -> list[dict]:
    url = source["url"]
    validate_fetch_url(url)
    request = Request(url, headers={
        "User-Agent": "ErdoOtthon-Web/0.17.0 (+public listing aggregator)",
        "Accept": "application/json, application/rss+xml, application/atom+xml, application/xml, text/html;q=0.9,*/*;q=0.5",
    })
    opener = build_opener(SafeHTTPSRedirect())
    try:
        with opener.open(request, timeout=18) as response:
            if urlsplit(response.geturl()).scheme != "https":
                raise ValueError("A feed nem biztonságos címre irányított át.")
            body = response.read(2_000_001)
            if len(body) > 2_000_000:
                raise ValueError("Az adatfolyam meghaladja a 2 MB-os méretkorlátot.")
            return parse_feed(body, source["type"], response.geturl())
    except HTTPError as exc:
        if exc.code == 429:
            retry_after = exc.headers.get("Retry-After", "")
            raise ValueError("HTTP 429 · A portál ideiglenesen korlátozta a kéréseket" + (f" · Retry-After: {retry_after}" if retry_after else "")) from exc
        raise ValueError(f"HTTP {exc.code}") from exc
    except URLError as exc:
        raise ValueError("A forrás nem érhető el: " + clean_text(exc.reason, 200)) from exc


class Store:
    def __init__(self, path: Path = DB_PATH):
        path.parent.mkdir(parents=True, exist_ok=True)
        self.lock = threading.RLock()
        self.db = sqlite3.connect(path, check_same_thread=False, timeout=20)
        self.db.row_factory = sqlite3.Row
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.execute("PRAGMA busy_timeout=20000")
        self.db.executescript("""
            CREATE TABLE IF NOT EXISTS sources (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL, url TEXT NOT NULL UNIQUE, type TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1, last_sync INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'Még nem frissült'
            );
            CREATE TABLE IF NOT EXISTS details (
                url TEXT PRIMARY KEY, checked_at INTEGER NOT NULL, advertiser_key TEXT NOT NULL DEFAULT '',
                advertiser_type TEXT NOT NULL DEFAULT 'unknown', agency_name TEXT NOT NULL DEFAULT '',
                error TEXT NOT NULL DEFAULT ''
            );
            CREATE TABLE IF NOT EXISTS photos (
                photo_url TEXT PRIMARY KEY, listing_url TEXT NOT NULL, sha TEXT NOT NULL DEFAULT '',
                dhash TEXT NOT NULL DEFAULT '', flags TEXT NOT NULL DEFAULT '[]', checked_at INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS photos_listing ON photos(listing_url);
            CREATE TABLE IF NOT EXISTS geocode_cache (
                query TEXT PRIMARY KEY, latitude REAL, longitude REAL, checked_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS listings (
                url TEXT PRIMARY KEY, source_id INTEGER NOT NULL, data TEXT NOT NULL,
                first_seen INTEGER NOT NULL, last_seen INTEGER NOT NULL,
                saved INTEGER NOT NULL DEFAULT 0, ignored INTEGER NOT NULL DEFAULT 0
            );
        """)
        with self.lock:
            self.db.executemany(
                "INSERT OR IGNORE INTO sources(name,url,type) VALUES(?,?,?)",
                DEFAULT_SOURCES,
            )
            self.db.commit()

    def source(self, source_id: int):
        with self.lock:
            row = self.db.execute("SELECT * FROM sources WHERE id=?", (source_id,)).fetchone()
            return dict(row) if row else None

    def sources(self):
        with self.lock:
            return [dict(row) for row in self.db.execute("SELECT * FROM sources ORDER BY id DESC")]

    def enabled_sources(self):
        with self.lock:
            return [dict(row) for row in self.db.execute(
                "SELECT * FROM sources WHERE enabled=1 AND type NOT IN ('facebook','manual') ORDER BY id"
            )]

    def add_source(self, name: str, url: str, source_type: str, status: str = "Még nem frissült") -> int:
        with self.lock:
            cur = self.db.execute(
                "INSERT INTO sources(name,url,type,status) VALUES(?,?,?,?)",
                (name, url, source_type, status),
            )
            self.db.commit()
            return int(cur.lastrowid)

    def source_by_url(self, url: str):
        with self.lock:
            row = self.db.execute("SELECT * FROM sources WHERE url=?", (url,)).fetchone()
            return dict(row) if row else None

    def add_group(self, name: str, url: str) -> int:
        return self.add_source(name, url, "facebook", "Kézi import · nincs automatikus figyelés")

    def remove_source(self, source_id: int) -> None:
        with self.lock:
            self.db.execute("DELETE FROM listings WHERE source_id=?", (source_id,))
            self.db.execute("DELETE FROM sources WHERE id=?", (source_id,))
            self.db.commit()

    def set_enabled(self, source_id: int, enabled: bool) -> None:
        with self.lock:
            self.db.execute("UPDATE sources SET enabled=? WHERE id=?", (1 if enabled else 0, source_id))
            self.db.commit()

    def source_status(self, source_id: int, status: str) -> None:
        with self.lock:
            self.db.execute("UPDATE sources SET status=?,last_sync=? WHERE id=?", (status[:1000], now_ms(), source_id))
            self.db.commit()

    def toggle_saved(self, url: str) -> None:
        with self.lock:
            self.db.execute("UPDATE listings SET saved=1-saved WHERE url=?", (url,))
            self.db.commit()

    def set_ignored(self, url: str, ignored: bool) -> None:
        with self.lock:
            self.db.execute("UPDATE listings SET ignored=? WHERE url=?", (1 if ignored else 0, url))
            self.db.commit()

    def listing(self, url: str):
        with self.lock:
            row = self.db.execute("SELECT * FROM listings WHERE url=?", (url,)).fetchone()
            return dict(row) if row else None

    def manual_source(self) -> int:
        with self.lock:
            self.db.execute(
                "INSERT OR IGNORE INTO sources(name,url,type,enabled,status) VALUES('Saját import','local://manual','manual',0,'Kézi import')"
            )
            row = self.db.execute("SELECT id FROM sources WHERE url='local://manual'").fetchone()
            self.db.commit()
            return int(row["id"])

    def upsert(self, source_id: int, incoming: dict) -> tuple[int, dict]:
        item = normalize_listing(incoming)
        url = item["url"]
        with self.lock:
            old = self.db.execute("SELECT * FROM listings WHERE url=?", (url,)).fetchone()
            saved = int(old["saved"]) if old else 0
            ignored = int(old["ignored"]) if old else 0
            first_seen = int(old["first_seen"]) if old else now_ms()
            if old:
                previous = json.loads(old["data"])
                merged = dict(previous)
                for key, value in item.items():
                    if value is not None and value != "":
                        merged[key] = value
                item = merged
            self.db.execute("""
                INSERT INTO listings(url,source_id,data,first_seen,last_seen,saved,ignored)
                VALUES(?,?,?,?,?,?,?)
                ON CONFLICT(url) DO UPDATE SET
                    source_id=excluded.source_id,data=excluded.data,last_seen=excluded.last_seen,
                    saved=excluded.saved,ignored=excluded.ignored
            """, (url, source_id, json.dumps(item, ensure_ascii=False), first_seen, now_ms(), saved, ignored))
            self.db.commit()
            return (0 if old else 1), item

    def cached_geocode(self, query: str):
        with self.lock:
            row = self.db.execute("SELECT latitude, longitude, checked_at FROM geocode_cache WHERE query=?", (query,)).fetchone()
            return dict(row) if row else None

    def store_geocode(self, query: str, point) -> None:
        with self.lock:
            self.db.execute("INSERT OR REPLACE INTO geocode_cache(query,latitude,longitude,checked_at) VALUES(?,?,?,?)",
                            (query, point[0] if point else None, point[1] if point else None, now_ms()))
            self.db.commit()

    def details_due(self, limit: int) -> list[str]:
        cutoff = now_ms() - DETAIL_RECHECK_MS
        with self.lock:
            rows = self.db.execute("""
                SELECT l.url FROM listings l LEFT JOIN details d ON d.url=l.url
                JOIN sources s ON s.id=l.source_id
                WHERE s.type NOT IN ('manual','facebook')
                  AND (d.url IS NULL OR d.checked_at < ? OR (d.error != '' AND d.checked_at < ?))
                ORDER BY d.url IS NOT NULL, l.first_seen DESC LIMIT ?""", (cutoff, now_ms() - 6 * 3600 * 1000, limit)).fetchall()
            return [row["url"] for row in rows]

    def store_detail(self, url: str, key: str, kind: str, agency: str, error: str) -> None:
        with self.lock:
            self.db.execute("INSERT OR REPLACE INTO details(url,checked_at,advertiser_key,advertiser_type,agency_name,error) VALUES(?,?,?,?,?,?)",
                            (url, now_ms(), key, kind, agency, error))
            self.db.commit()

    def known_photo(self, photo_url: str) -> bool:
        with self.lock:
            return self.db.execute("SELECT 1 FROM photos WHERE photo_url=?", (photo_url,)).fetchone() is not None

    def store_photo(self, photo_url: str, listing_url: str, scan: dict) -> None:
        with self.lock:
            self.db.execute("INSERT OR REPLACE INTO photos(photo_url,listing_url,sha,dhash,flags,checked_at) VALUES(?,?,?,?,?,?)",
                            (photo_url, listing_url, scan["sha"], scan.get("dhash", ""), json.dumps(scan["flags"], ensure_ascii=False), now_ms()))
            self.db.commit()

    def trust_inputs(self) -> tuple[dict, dict]:
        with self.lock:
            details = {row["url"]: dict(row) for row in self.db.execute("SELECT * FROM details")}
            photos: dict[str, list] = {}
            for row in self.db.execute("SELECT listing_url, sha, dhash, flags FROM photos WHERE sha != ''"):
                photos.setdefault(row["listing_url"], []).append({"sha": row["sha"], "dhash": row["dhash"], "flags": json.loads(row["flags"])})
            return details, photos

    def update_data(self, url: str, item: dict) -> None:
        with self.lock:
            self.db.execute("UPDATE listings SET data=? WHERE url=?", (json.dumps(item, ensure_ascii=False), url))
            self.db.commit()

    def all_listings(self):
        with self.lock:
            rows = self.db.execute("SELECT * FROM listings ORDER BY first_seen DESC LIMIT 1000").fetchall()
            return [dict(row) for row in rows]

    def count_listings(self):
        with self.lock:
            row = self.db.execute("SELECT COUNT(*) AS n FROM listings").fetchone()
            return int(row["n"])

    def close(self):
        with self.lock:
            self.db.close()


def haversine_m(lat1: float, lon1: float, lat2: float, lon2: float) -> int:
    import math
    rad = math.pi / 180
    dlat = (lat2 - lat1) * rad
    dlon = (lon2 - lon1) * rad
    a = math.sin(dlat / 2) ** 2 + math.cos(lat1 * rad) * math.cos(lat2 * rad) * math.sin(dlon / 2) ** 2
    return round(12_742_000 * math.asin(min(1, math.sqrt(a))) / 2)


class Catalog:
    def __init__(self, assets: Path = ASSET_DIR):
        self.transit, self.shops, self.transit_meta, self.shop_date = self._load_nearby(assets / "budapest-nearby.tsv.gz")
        self.crimes, self.crime_meta = self._load_crimes(assets / "budapest-crime-365.csv.gz")
        self.crime_grid, self.transit_grid, self.shop_grid = {}, {}, {}
        self.summary_cache = {}
        self.cache_lock = threading.RLock()
        for point in self.crimes:
            self.crime_grid.setdefault(self._cell(point[0], point[1]), []).append(point)
        for point in self.transit:
            self.transit_grid.setdefault(self._cell(point["latitude"], point["longitude"]), []).append(point)
        for point in self.shops:
            self.shop_grid.setdefault(self._cell(point["latitude"], point["longitude"]), []).append(point)

    @staticmethod
    def _cell(lat, lon):
        return math.floor(lat * 100), math.floor(lon * 100)

    def _nearby_cells(self, grid, lat, lon, lat_span=2, lon_span=2):
        row, col = self._cell(lat, lon)
        for dy in range(-lat_span, lat_span + 1):
            for dx in range(-lon_span, lon_span + 1):
                yield from grid.get((row + dy, col + dx), ())

    @staticmethod
    def _load_nearby(path: Path):
        transit, shops = [], []
        meta = {"transitSource": "BKK GTFS, 2852.20261117", "transitValidTo": "2027-01-01"}
        shop_date = "2026-11-17"
        with gzip.open(path, "rt", encoding="utf-8") as stream:
            first = stream.readline().strip()
            for part in first.lstrip("#").split(";"):
                if "=" in part:
                    k, v = part.split("=", 1)
                    if k == "bkk_feed": meta["transitSource"] = "BKK GTFS, " + v
                    if k == "valid_to": meta["transitValidTo"] = v
                    if k == "osm_retrieved": shop_date = v
            for line in stream:
                cols = line.rstrip("\n").split("\t", 4)
                if len(cols) != 5:
                    continue
                try:
                    p = {"kind": cols[0], "latitude": float(cols[1]), "longitude": float(cols[2]), "name": cols[3], "detail": cols[4]}
                except ValueError:
                    continue
                (transit if p["kind"] == "T" else shops).append(p)
        return transit, shops, meta, shop_date

    @staticmethod
    def _load_crimes(path: Path):
        points = []
        meta = {}
        with gzip.open(path, "rt", encoding="utf-8") as stream:
            header = stream.readline().strip().lstrip("#")
            for part in header.split(";"):
                if "=" in part:
                    k, v = part.split("=", 1)
                    meta[k] = v
            for line in stream:
                cols = line.rstrip("\n").split(",")
                if len(cols) != 4:
                    continue
                try:
                    day = dt.date.fromisoformat(cols[2].replace(".", "-"))
                    points.append((float(cols[0]), float(cols[1]), day, int(cols[3])))
                except (ValueError, IndexError):
                    continue
        return points, meta

    def nearby(self, lat: float, lon: float) -> dict:
        def nearest(points, limit_m):
            matches = []
            grid = self.transit_grid if points is self.transit else self.shop_grid
            for p in self._nearby_cells(grid, lat, lon):
                distance = haversine_m(lat, lon, p["latitude"], p["longitude"])
                if distance <= limit_m:
                    matches.append((distance, p))
            matches.sort(key=lambda m: m[0])
            return matches

        transit_matches = nearest(self.transit, 1000)
        transit, seen = [], set()
        for distance, p in transit_matches:
            key = p["name"].casefold()
            if key in seen:
                continue
            seen.add(key)
            routes = []
            for other_distance, other in transit_matches:
                if other["name"].casefold() == key and abs(other_distance - distance) <= 250:
                    routes.extend(route.strip() for route in other["detail"].split(",") if route.strip())
            transit.append({
                "name": p["name"], "detail": ", ".join(dict.fromkeys(routes))[:300],
                "distanceM": distance, "latitude": p["latitude"], "longitude": p["longitude"],
            })
            if len(transit) == 5: break
        shops = [{
            "name": p["name"], "detail": p["detail"], "distanceM": distance,
            "latitude": p["latitude"], "longitude": p["longitude"],
        } for distance, p in nearest(self.shops, 1200)[:5]]
        return {"transit": transit, "shopping": shops}

    def crime_summary(self, lat: float, lon: float) -> dict:
        key = (round(lat, 5), round(lon, 5))
        with self.cache_lock:
            cached = self.summary_cache.get(key)
        if cached is not None:
            return cached
        today = dt.date.today()
        cutoff = today - dt.timedelta(days=364)
        try:
            latest_data = dt.date.fromisoformat(self.crime_meta["last"].replace(".", "-"))
        except (KeyError, ValueError):
            latest_data = today
        first_month = dt.date(cutoff.year, cutoff.month, 1)
        last_month = dt.date(latest_data.year, latest_data.month, 1)
        if last_month < first_month:
            last_month = first_month
        months = []
        cursor = first_month
        while cursor <= last_month:
            months.append(cursor)
            cursor = dt.date(cursor.year + (cursor.month == 12), 1 if cursor.month == 12 else cursor.month + 1, 1)
        counts_by_month = {m: 0 for m in months}
        categories = [0] * len(CATEGORIES)
        total = 0
        for plat, plon, day, category in self._nearby_cells(self.crime_grid, lat, lon):
            if day < cutoff or category < 0 or category >= len(categories):
                continue
            if haversine_m(lat, lon, plat, plon) <= 1000:
                total += 1
                categories[category] += 1
                month = dt.date(day.year, day.month, 1)
                if month in counts_by_month:
                    counts_by_month[month] += 1
        monthly = [{"month": f"{m.year:04d}-{m.month:02d}", "label": f"{['jan.','feb.','márc.','ápr.','máj.','jún.','júl.','aug.','szept.','okt.','nov.','dec.'][m.month-1]} {str(m.year)[2:]}", "count": counts_by_month[m]} for m in months]
        try:
            latest_covered = dt.date(latest_data.year, latest_data.month, 1)
            latest_covered = dt.date(latest_covered.year - (latest_covered.month == 1), 12 if latest_covered.month == 1 else latest_covered.month - 1, 1)
            end = months.index(latest_covered)
        except (ValueError, IndexError):
            end = -1
        trend, comparison, percent = "nincs elég adat", "legalább hat teljes hónap szükséges", None
        if end >= 5:
            recent = sum(counts_by_month[months[i]] for i in range(end - 2, end + 1))
            previous = sum(counts_by_month[months[i]] for i in range(end - 5, end - 2))
            if previous == 0:
                trend = "nagyjából változatlan" if recent == 0 else "emelkedő"
            else:
                percent = round((recent - previous) * 100 / previous)
                trend = "emelkedő" if percent > 10 else "csökkenő" if percent < -10 else "nagyjából változatlan"
            a, b = months[end - 5], months[end - 3]
            c, d = months[end - 2], months[end]
            comparison = f"{a.month}/{a.year}–{b.month}/{b.year} → {c.month}/{c.year}–{d.month}/{d.year}"
        first = max(cutoff, dt.date.fromisoformat(self.crime_meta.get("first", cutoff.isoformat()).replace(".", "-")))
        stale = latest_data < today - dt.timedelta(days=60)
        result = {
            "count": total,
            "categories": [{"name": CATEGORIES[i], "count": count} for i, count in enumerate(categories) if count],
            "monthly": monthly, "trend": trend, "trendComparison": comparison,
            "trendPercent": percent, "first": first.strftime("%Y.%m.%d"),
            "last": self.crime_meta.get("last", ""), "retrieved": self.crime_meta.get("retrieved", ""),
            "stale": stale,
        }
        with self.cache_lock:
            self.summary_cache[key] = result
        return result

    def crime_events(self, lat: float, lon: float) -> dict:
        cutoff = dt.date.today() - dt.timedelta(days=364)
        matches = []
        for plat, plon, day, category in self._nearby_cells(self.crime_grid, lat, lon):
            if day >= cutoff and 0 <= category < len(CATEGORIES) and haversine_m(lat, lon, plat, plon) <= 1000:
                matches.append({"latitude": plat, "longitude": plon, "date": day.strftime("%Y.%m.%d"), "category": CATEGORIES[category], "_day": day})
        matches.sort(key=lambda x: x["_day"], reverse=True)
        total = len(matches)
        matches = matches[:500]
        for item in matches:
            item.pop("_day", None)
        return {
            "available": True, "latitude": lat, "longitude": lon,
            "count": total, "plotted": len(matches), "truncated": total > len(matches),
            "first": self.crime_meta.get("first", ""), "last": self.crime_meta.get("last", ""),
            "retrieved": self.crime_meta.get("retrieved", ""), "events": matches,
        }

    def metadata(self) -> dict:
        try:
            latest = dt.date.fromisoformat(self.crime_meta["last"].replace(".", "-"))
            stale = latest < dt.date.today() - dt.timedelta(days=60)
        except (KeyError, ValueError):
            stale = True
        return {
            "source": "Rendőrségi Térképtár · CRIME_365_ALL_CRIME",
            "url": "https://terkep.police.hu/portal/bunugyi",
            "retrieved": self.crime_meta.get("retrieved", ""),
            "first": self.crime_meta.get("first", ""),
            "last": self.crime_meta.get("last", ""),
            "radiusM": 1000, "eventCountBudapestBox": len(self.crimes), "stale": stale,
        }


class WebApp:
    def __init__(self):
        self.store = Store()
        self.catalog = Catalog()
        self.refresh_lock = threading.Lock()
        self.refreshing = False

    def state(self):
        sources = [{
            "id": s["id"], "name": s["name"], "url": s["url"], "type": s["type"],
            "enabled": bool(s["enabled"]), "lastSync": s["last_sync"], "status": s["status"],
        } for s in self.store.sources()]
        listings = []
        source_by_id = {s["id"]: s for s in sources}
        for row in self.store.all_listings():
            item = json.loads(row["data"])
            item.update({
                "sourceId": row["source_id"], "saved": bool(row["saved"]),
                "ignored": bool(row["ignored"]), "firstSeen": row["first_seen"],
                "lastSeen": row["last_seen"],
            })
            try:
                lat, lon = float(item["latitude"]), float(item["longitude"])
                if in_data_box(lat, lon):
                    item["crimeSummary"] = self.catalog.crime_summary(lat, lon)
                    item["nearby"] = self.catalog.nearby(lat, lon)
            except (KeyError, TypeError, ValueError):
                pass
            listings.append(item)
        return {
            "sources": sources, "listings": listings,
            "crimeData": self.catalog.metadata(),
            "nearbyData": {
                "transitSource": self.catalog.transit_meta["transitSource"],
                "transitValidTo": self.catalog.transit_meta["transitValidTo"],
                "shoppingSource": "OpenStreetMap",
                "shoppingRetrieved": self.catalog.shop_date,
            },
            "refreshing": self.refreshing,
        }

    def crime_map(self, url: str) -> dict:
        row = self.store.listing(url)
        if not row:
            return {"available": False, "message": "A hirdetés nem található."}
        item = json.loads(row["data"])
        try:
            lat, lon = float(item["latitude"]), float(item["longitude"])
        except (KeyError, TypeError, ValueError):
            return {"available": False, "message": "Ehhez a hirdetéshez nincs térképi helyadat."}
        if not in_data_box(lat, lon):
            return {"available": False, "message": "A rendőrségi pillanatkép csak Budapestet és közvetlen környékét fedi le."}
        return self.catalog.crime_events(lat, lon) | {"url": url}

    def refresh(self):
        if not self.refresh_lock.acquire(blocking=False):
            return False
        self.refreshing = True
        try:
            threading.Thread(target=self._refresh_worker, daemon=True, name="home-refresh").start()
        except Exception:
            self.refreshing = False
            self.refresh_lock.release()
            raise
        return True

    def _refresh_worker(self):
        try:
            sources = self.store.enabled_sources()
            with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
                futures = {pool.submit(fetch_source, source): source for source in sources}
                for future in concurrent.futures.as_completed(futures):
                    source = futures[future]
                    try:
                        rows = future.result()
                        added = 0
                        for row in rows:
                            count, _ = self.store.upsert(source["id"], row)
                            added += count
                        self.store.source_status(source["id"], f"OK · {len(rows)} hirdetés · {added} új")
                    except Exception as exc:
                        previous = source.get("status", "")
                        if "HTTP 429" in previous and now_ms() - int(source.get("last_sync") or 0) < 60 * 60 * 1000:
                            continue
                        self.store.source_status(source["id"], "Hiba: " + clean_text(exc, 400))
            self.locate_listings()
            self.check_details()
            self.apply_trust()
        finally:
            self.refreshing = False
            self.refresh_lock.release()

    def locate_listings(self, limit: int | None = None) -> dict:
        """Re-parse stored places and geocode street addresses (cached; failures retried after 30 days)."""
        budget = GEOCODE_LIMIT if limit is None else limit
        stats = {"located": 0, "area": 0, "unlocated": 0, "lookups": 0}
        for row in self.store.all_listings():
            item = json.loads(row["data"])
            before = json.dumps(item, sort_keys=True, ensure_ascii=False)
            source_point = (item.get("latitude") is not None and item.get("locationPrecision") not in ("area", "street")
                            and "Nominatim" not in str(item.get("locationLabel") or ""))
            if not source_point:
                # Area and geocoded places are recomputed from the text; lookups come from the cache.
                item["latitude"] = item["longitude"] = None
                item["locationPrecision"] = item["locationBounds"] = item["locationLabel"] = ""
                item.pop("geocodeQuery", None)
                resolve_place(item)
                apply_neighborhood_location(item)
                raw = item.get("geocodeQuery")
                if raw and item.get("locationPrecision") in ("", "area", None):
                    query = json.loads(raw)
                    cached = self.store.cached_geocode(raw)
                    fresh = cached and (cached["latitude"] is not None or now_ms() - cached["checked_at"] < 30 * 86400 * 1000)
                    if not fresh and GEOCODE_ENABLED and budget > 0:
                        budget -= 1
                        stats["lookups"] += 1
                        try:
                            point = geocode_street(query)
                        except Exception:
                            point = None
                            cached = None
                        else:
                            self.store.store_geocode(raw, point)
                            cached = {"latitude": point[0] if point else None, "longitude": point[1] if point else None}
                    if cached and cached.get("latitude") is not None:
                        apply_geocode(item, (cached["latitude"], cached["longitude"]), query)
                apply_area_location(item)
            if item.get("locationPrecision") in ("point", "street"):
                stats["located"] += 1
            elif item.get("locationPrecision") == "area":
                stats["area"] += 1
            else:
                stats["unlocated"] += 1
            if json.dumps(item, sort_keys=True, ensure_ascii=False) != before:
                self.store.update_data(row["url"], item)
        return stats

    def _check_one(self, url: str) -> None:
        apex = _portal_apex(urlsplit(url).hostname or "")
        try:
            body = fetch_bytes(url, 3_000_000, "text/html").decode("utf-8", "replace")
            detail = trust.parse_detail(body, url, apex)
        except Exception as exc:
            self.store.store_detail(url, "", "unknown", "", clean_text(exc, 200) or "Hiba")
            return
        key = trust.advertiser_key(apex, detail["name"])
        # Only company names are kept; people (private advertisers, agents) are stored as an anonymous key.
        agency = trust.company_name(detail["name"]) if detail["type"] == "agency" else ""
        for photo_url in detail["photos"][:PHOTOS_PER_LISTING]:
            if self.store.known_photo(photo_url):
                continue
            try:
                scan = trust.scan_image(fetch_bytes(photo_url, 6_000_000, "image/*"))
            except Exception:
                continue
            self.store.store_photo(photo_url, url, scan)
        self.store.store_detail(url, key, detail["type"], agency, "")

    def check_details(self, limit: int | None = None) -> int:
        """Fetch due detail pages (advertiser, photos) three at a time."""
        urls = self.store.details_due(DETAIL_LIMIT if limit is None else limit)
        with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
            list(pool.map(self._check_one, urls))
        return len(urls)

    def apply_trust(self) -> dict:
        rows = self.store.all_listings()
        items = [json.loads(row["data"]) for row in rows]
        details, photos = self.store.trust_inputs()
        results = trust.build_trust(items, details, photos)
        levels: dict[str, int] = {}
        for item in items:
            result = results.get(item["url"])
            levels[result["level"]] = levels.get(result["level"], 0) + 1
            if item.get("trust") != result:
                item["trust"] = result
                self.store.update_data(item["url"], item)
        return levels

    def import_facebook_posts(self, raw) -> dict:
        """Import posts collected by the fb-collector bookmarklet from a group the user can see."""
        data = json.loads(raw) if isinstance(raw, str) else raw
        if not isinstance(data, dict) or data.get("type") != "erdo-otthon-facebook" or not isinstance(data.get("posts"), list):
            raise ValueError("Ez nem az ErdőOtthon Facebook-gyűjtő által másolt adat.")
        group = data.get("group") or {}
        parsed = urlsplit(str(group.get("url", "")))
        if parsed.scheme != "https" or parsed.hostname not in FACEBOOK_HOSTS or not re.fullmatch(r"/groups/[A-Za-z0-9._-]+/?", parsed.path):
            raise ValueError("A csoport címe nem érvényes facebook.com/groups/… link.")
        group_url = "https://www.facebook.com" + parsed.path.rstrip("/")
        source = self.store.source_by_url(group_url)
        if source and source["type"] != "facebook":
            raise ValueError("Ez a cím már más típusú forrásként szerepel.")
        source_id = source["id"] if source else self.store.add_group(clean_text(group.get("name"), 100) or "Facebook-csoport", group_url)
        imported = new = searches = skipped = 0
        for post in data["posts"][:300]:
            if not isinstance(post, dict):
                continue
            url = str(post.get("url", ""))
            target = urlsplit(url)
            text = clean_text(post.get("text"), 5000)
            if target.scheme != "https" or target.hostname not in FACEBOOK_HOSTS or not target.path.startswith(parsed.path.rstrip("/")) or len(text) < 30:
                skipped += 1
                continue
            if _SEARCH_POST.search(text[:200]):
                searches += 1
                continue
            first_line = next((line for line in str(post.get("text", "")).splitlines() if len(line.strip()) > 8), text)
            added, _ = self.store.upsert(source_id, {
                "url": url, "title": clean_text(first_line, 140), "description": text,
                "priceHuf": parse_post_price(text),
                "kind": "sale" if re.search(r"(?iu)\beladó\b", text) and not re.search(r"(?iu)\b(kiadó|albérlet)", text) else "rent",
            })
            imported += 1
            new += added
        self.store.source_status(source_id, f"Kézi import · {imported} bejegyzés ({new} új) · utolsó: {dt.datetime.now().strftime('%Y-%m-%d %H:%M')}")
        threading.Thread(target=self._after_import, daemon=True, name="facebook-import").start()
        parts = [f"{imported} bejegyzés importálva ({new} új)"]
        if searches:
            parts.append(f"{searches} lakáskereső bejegyzés kihagyva")
        if skipped:
            parts.append(f"{skipped} érvénytelen vagy túl rövid kihagyva")
        return {"ok": True, "message": " · ".join(parts) + "."}

    def _after_import(self):
        try:
            self.locate_listings(limit=30)
            self.apply_trust()
        except Exception:
            pass

    def action(self, payload: dict) -> dict:
        action = payload.get("action")
        if action == "addSource":
            raw = payload.get("raw") or {}
            if isinstance(raw, str): raw = json.loads(raw)
            name, url, source_type = clean_text(raw.get("name"), 100), str(raw.get("url", "")).strip(), raw.get("type")
            if not name or source_type not in ("json", "rss"):
                raise ValueError("Név, HTTPS URL és RSS/JSON típus szükséges.")
            validate_fetch_url(url)
            self.store.add_source(name, url, source_type)
        elif action == "addFacebookGroup":
            raw = payload.get("raw") or {}
            if isinstance(raw, str): raw = json.loads(raw)
            name = clean_text(raw.get("name"), 100)
            parsed = urlsplit(str(raw.get("url", "")).strip())
            if not name or parsed.scheme != "https" or parsed.hostname not in ("facebook.com", "www.facebook.com", "m.facebook.com", "web.facebook.com") or not re.fullmatch(r"/groups/[A-Za-z0-9._-]+/?", parsed.path):
                raise ValueError("Közvetlen HTTPS Facebook-csoportlink szükséges (facebook.com/groups/…).")
            self.store.add_group(name, "https://www.facebook.com" + parsed.path.rstrip("/"))
        elif action == "importFacebookPosts":
            return self.import_facebook_posts(payload.get("raw") or "")
        elif action == "removeSource":
            self.store.remove_source(int(payload.get("id", 0)))
        elif action == "setEnabled":
            self.store.set_enabled(int(payload.get("id", 0)), bool(payload.get("enabled")))
        elif action == "toggleSaved":
            self.store.toggle_saved(str(payload.get("url", "")))
        elif action == "ignoreListing":
            self.store.set_ignored(str(payload.get("url", "")), True)
        elif action == "restoreListing":
            self.store.set_ignored(str(payload.get("url", "")), False)
        elif action == "addManual":
            raw = payload.get("raw") or {}
            if isinstance(raw, str): raw = json.loads(raw)
            source_id = int(raw.get("groupSourceId") or 0)
            source = self.store.source(source_id) if source_id else None
            if not source or source["type"] != "facebook":
                source_id = self.store.manual_source()
            _, item = self.store.upsert(source_id, raw)
            return {"ok": True, "message": "Hirdetés importálva."}
        elif action == "refreshLocation":
            raise ValueError("A helyadat még nem található a hirdetés adatlapján. A kézi importnál adj meg térképi pontot, ha ismert.")
        elif action == "refresh":
            started = self.refresh()
            return {"ok": True, "message": "Forrásfrissítés elindult." if started else "A forrásfrissítés már fut."}
        else:
            raise ValueError("Ismeretlen művelet.")
        return {"ok": True, "message": "Mentve."}


APP = None
APP_LOCK = threading.Lock()


def get_app() -> WebApp:
    global APP
    if APP is None:
        with APP_LOCK:
            if APP is None:
                APP = WebApp()
    return APP


class Handler(BaseHTTPRequestHandler):
    server_version = "ErdoOtthonWeb/0.17.0"

    def log_message(self, fmt, *args):
        # Avoid logging full query strings or source URLs.
        print(f"{self.address_string()} {self.command} {self.path.split('?', 1)[0]} {args[1] if len(args) > 1 else ''}")

    def _headers(self, status=200, content_type="application/json; charset=utf-8", length=0):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(length))
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "strict-origin-when-cross-origin")
        self.send_header("X-Frame-Options", "DENY")
        self.send_header("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https://tile.openstreetmap.org; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'")
        self.end_headers()

    def _authorized(self) -> bool:
        if not APP_PASSWORD:
            return True
        header = self.headers.get("Authorization", "")
        if not header.startswith("Basic "):
            return False
        try:
            decoded = base64.b64decode(header[6:], validate=True).decode("utf-8")
            password = decoded.split(":", 1)[1]
        except (ValueError, UnicodeDecodeError, IndexError):
            return False
        import hmac
        return hmac.compare_digest(password, APP_PASSWORD)

    def _auth_gate(self) -> bool:
        if self._authorized():
            return True
        self.send_response(401)
        # HTTP response headers use latin-1 in BaseHTTPRequestHandler; keep the challenge realm ASCII.
        self.send_header("WWW-Authenticate", 'Basic realm="ErdoOtthon", charset="UTF-8"')
        self.send_header("Content-Length", "0")
        self.end_headers()
        return False

    def _json(self, value, status=200):
        body = json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
        self._headers(status, "application/json; charset=utf-8", len(body))
        self.wfile.write(body)

    def _origin_ok(self):
        origin = self.headers.get("Origin")
        if not origin:
            return True
        host = self.headers.get("Host", "")
        return urlsplit(origin).netloc.lower() == host.lower()

    def do_GET(self):
        parsed = urlsplit(self.path)
        if parsed.path == "/health":
            return self._json({"ok": True, "service": "erdo-otthon-web"})
        if not self._auth_gate():
            return
        if parsed.path == "/api/state":
            return self._json(get_app().state())
        if parsed.path == "/api/crime-map":
            params = parse_qs(parsed.query)
            url = params.get("url", [""])[0]
            return self._json(get_app().crime_map(url))
        relative = unquote(parsed.path.lstrip("/")) or "index.html"
        target = (ASSET_DIR / relative).resolve()
        if not target.is_relative_to(ASSET_DIR.resolve()) or not target.is_file():
            return self._json({"error": "Nem található."}, 404)
        data = target.read_bytes()
        mime = mimetypes.guess_type(str(target))[0] or "application/octet-stream"
        if mime.startswith("text/") or mime in ("application/javascript", "application/json"):
            mime += "; charset=utf-8"
        self._headers(200, mime, len(data))
        self.wfile.write(data)

    def do_POST(self):
        if not self._auth_gate():
            return
        if not self._origin_ok():
            return self._json({"error": "A kérés forrása nem egyezik az alkalmazás címével."}, 403)
        if urlsplit(self.path).path != "/api/action":
            return self._json({"error": "Nem található."}, 404)
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if length <= 0 or length > 128_000:
                raise ValueError("A kéréstörzs mérete érvénytelen.")
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
            if not isinstance(payload, dict):
                raise ValueError("A kérés formátuma érvénytelen.")
            result = get_app().action(payload)
            self._json(result)
        except (ValueError, json.JSONDecodeError, KeyError) as exc:
            self._json({"error": clean_text(exc, 500)}, 400)
        except sqlite3.IntegrityError:
            self._json({"error": "Ez az adatfolyam már szerepel a listában."}, 409)


def refresh_loop():
    app = get_app()
    if AUTO_REFRESH:
        app.refresh()
    while True:
        time.sleep(REFRESH_INTERVAL)
        app.refresh()


def main():
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    app = get_app()
    if AUTO_REFRESH:
        threading.Thread(target=refresh_loop, daemon=True, name="periodic-refresh").start()
    server = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    server.daemon_threads = True
    print(f"ErdőOtthon web listening on 0.0.0.0:{PORT}; data directory {DATA_DIR}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
        app.store.close()


if __name__ == "__main__":
    main()
