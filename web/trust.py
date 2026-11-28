"""Advertiser and photo checks for listings (dependency-free; Pillow optional).

Everything here produces *signals*, not verdicts. AI image manipulation cannot be
measured reliably from a JPEG, so the photo check only reports what the files
themselves declare (C2PA / IPTC provenance, generator or editor tags) and photos
that also appear in other listings.
"""
from __future__ import annotations

import hashlib
import html
import io
import re
import statistics
from urllib.parse import urljoin

try:  # Optional: perceptual hashes catch re-encoded copies of the same photo.
    from PIL import Image  # type: ignore
except Exception:  # pragma: no cover - depends on the environment
    Image = None

AGENCY_WORDS = re.compile(
    r"(?iu)\b(kft|bt|zrt|nyrt|ingatlan\w*|iroda|realty|real estate|invest\w*|apartments?|centrum|house|"
    r"group|office|properties|property|home|homes|otthon centrum|duna house|lakáspont|ingatlanpont)\b")

SCAM_PATTERNS = [
    (r"(?iu)(kaució|foglaló|bérleti díj)\w*[^.!?]{0,60}(előre|megtekintés előtt|személyes találkozó előtt)",
     "Pénzt kér a megtekintés előtt (kaució/foglaló előre)."),
    (r"(?iu)(külföldön|külföldre|németországban|angliában|ausztriában)\s+(élek|vagyok|dolgozom|tartózkodom|költöztem)",
     "A hirdető szerint külföldön van, ezért nem tud személyesen megmutatni."),
    (r"(?iu)(western union|moneygram|paysafe|revolut[- ]?link|kriptó|bitcoin)", "Szokatlan fizetési mód (pl. Western Union, kripto)."),
    (r"(?iu)(airbnb|booking)[^.!?]{0,40}(foglal|fizet|kauci)", "Platformon kívüli „Airbnb/Booking” fizetésre terel."),
    (r"(?iu)(kulcs\w*)[^.!?]{0,40}(futár|postán|postai úton|csomagban)", "A kulcsot futárral/postán küldené."),
    (r"(?iu)(csak|kizárólag)\s+(e-?mail|whatsapp|viber|telegram)", "Csak e-mailen vagy üzenetküldőn érhető el."),
]

AI_DECLARED = [
    (b"trainedAlgorithmicMedia", "A kép metaadata szerint AI-val generált (IPTC DigitalSourceType)."),
    (b"compositeWithTrainedAlgorithmicMedia", "A kép metaadata szerint AI-val módosított/kiegészített (IPTC)."),
    (b"algorithmicMedia", "A kép metaadata szerint algoritmussal előállított."),
]
AI_GENERATORS = re.compile(
    rb"(?i)(midjourney|dall[\xb7\- ]?e|stable[ _-]?diffusion|sdxl|adobe firefly|generative fill|"
    rb"novelai|leonardo\.ai|ideogram|google imagen|flux\.1|comfyui|automatic1111)")
EDITORS = re.compile(rb"(?i)(adobe photoshop[^\x00<\"]{0,30}|lightroom[^\x00<\"]{0,20}|snapseed|gimp|canva|picsart|luminar|faceapp)")

PHOTO_PATTERNS = {
    "koltozzbe.hu": r"https://k1-cdn\.koltozzbe\.hu/img2/1920x1080/[^\"'\s)]+?\.(?:jpe?g|png|webp)",
    "otthonterkep.hu": r"https://images2\.ingatlantajolo\.hu/user_\d+/ad_\d+/[^\"'\s)]+?\.(?:jpe?g|png|webp)",
    "alberlet.hu": r"(?:https://www\.alberlet\.hu)?/ingatlanok/\d{4}_\d+/[^\"'\s)]+?\.(?:jpe?g|png|webp)",
    "megveszlak.hu": r"(?:https://megveszlak\.hu)?/Uploads/\d+/[\w-]+\.(?:jpe?g|png|webp)",
}


def _text(fragment: str) -> str:
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"(?is)<[^>]+>", " ", fragment or ""))).strip()


def classify_name(name: str) -> str:
    return "agency" if name and AGENCY_WORDS.search(name) else "unknown"


def parse_detail(body: str, page_url: str, apex: str) -> dict:
    """Advertiser (name, type) and listing photo URLs from a portal detail page."""
    name, kind = "", "unknown"
    if apex == "koltozzbe.hu":
        match = re.search(r"Kedves\s+([^!<\n]{2,80}?)\s*!", body)
        name = _text(match.group(1)) if match else ""
        if name.casefold() in ("hirdető", "hirdetö"):
            name = ""
        kind = classify_name(name)
    elif apex == "otthonterkep.hu":
        start = body.find('id="contact-box"')
        box = body[start:start + 6000] if start >= 0 else ""
        match = re.search(r"(?is)<b>(.*?)</b>", box)
        name = _text(match.group(1)) if match else ""
        if re.search(r"(?iu)magánszemély", _text(box)):
            kind = "private"
        elif "agent_pix" in box:
            kind = "agency"
        else:
            kind = classify_name(name)
    elif apex == "alberlet.hu":
        match = re.search(r"(?is)class=\"profile-name\"[^>]*>(.*?)</a>", body)
        name = _text(match.group(1)) if match else ""
        position = re.search(r"(?is)class=\"profile-position\"[^>]*>(.*?)</div>", body)
        agency = re.search(r"(?is)href=\"/ingatlaniroda/[^\"]+\"[^>]*>(.*?)</a>", position.group(1)) if position else None
        if agency:
            kind, name = "agency", _text(agency.group(1)) or name
        elif name:
            kind = "private"
    elif apex == "megveszlak.hu":
        match = re.search(r"(?is)Hirdető:\s*</span>\s*<span>([^<]{1,40})</span>", body)
        value = _text(match.group(1)).casefold() if match else ""
        kind = "agency" if value in ("cég", "iroda", "ingatlaniroda") else ("private" if "magán" in value else "unknown")
    elif apex == "ingatlanok.hu":
        match = re.search(r"(?is)class=\"sl_creator ([\w-]+)\".*?<h5[^>]*>(.*?)</h5>", body)
        if match:
            name = _text(match.group(2))
            kind = "agency" if "office" in match.group(1) else ("private" if "private" in match.group(1) else classify_name(name))
    photos, seen = [], set()
    pattern = PHOTO_PATTERNS.get(apex)
    candidates = re.findall(pattern, body) if pattern else []
    if not candidates:
        candidates = re.findall(r"(?is)<meta[^>]+property=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)", body)
    for raw in candidates:
        url = urljoin(page_url, html.unescape(raw))
        key = re.sub(r"-k\d+(?=\.\w+$)", "", url)  # same photo in several sizes
        if url.startswith("https://") and key not in seen:
            seen.add(key)
            photos.append(url)
    return {"name": name[:120], "type": kind, "photos": photos[:40]}


def company_name(name: str) -> str:
    """The company part of an advertiser label ("X Ingatlan - Agent Name" -> "X Ingatlan"); '' for people."""
    parts = [p.strip() for p in re.split(r"\s[-–|/]\s", name or "") if p.strip()]
    return " – ".join(p for p in parts if AGENCY_WORDS.search(p))


def advertiser_key(apex: str, name: str) -> str:
    norm = re.sub(r"\W+", " ", (name or "").casefold()).strip()
    return hashlib.sha256(f"{apex}|{norm}".encode("utf-8")).hexdigest()[:16] if norm else ""


def _metadata(data: bytes) -> bytes:
    """Only the metadata segments: pixel data can contain any byte string by chance."""
    if data[:2] == b"\xff\xd8":
        out, pos = [], 2
        while pos + 4 <= len(data) and data[pos] == 0xFF:
            marker = data[pos + 1]
            if marker == 0xDA:  # start of scan: image data follows
                break
            length = int.from_bytes(data[pos + 2:pos + 4], "big")
            out.append(data[pos + 4:pos + 2 + length])
            pos += 2 + length
        return b"".join(out)
    if data[:8] == b"\x89PNG\r\n\x1a\n":
        out, pos = [], 8
        while pos + 8 <= len(data):
            length = int.from_bytes(data[pos:pos + 4], "big")
            kind = data[pos + 4:pos + 8]
            if kind not in (b"IDAT", b"IEND"):
                out.append(kind + data[pos + 8:pos + 8 + length])
            pos += 12 + length
        return b"".join(out)
    return data[:65536]


def scan_image(data: bytes) -> dict:
    """Metadata provenance checks plus exact and (optionally) perceptual hashes."""
    meta = _metadata(data)
    flags = []
    for marker, text in AI_DECLARED:
        if marker in meta:
            flags.append({"level": "warning", "text": text})
            break
    generator = AI_GENERATORS.search(meta)
    if generator:
        flags.append({"level": "warning", "text": "AI-képgenerátor nyoma a fájlban: " + generator.group(1).decode("latin-1", "replace") + "."})
    if b"c2pa" in meta or b"jumb" in meta:
        flags.append({"level": "info", "text": "Tartalomhitelesítési (C2PA) adat van a fájlban."})
    if re.search(rb"tEXtparameters|Steps: \d+, Sampler", meta):
        flags.append({"level": "warning", "text": "Stable Diffusion generálási paraméterek a PNG-ben."})
    editor = EDITORS.search(meta)
    if editor:
        flags.append({"level": "info", "text": "Szerkesztőprogram nyoma: " + editor.group(1).decode("latin-1", "replace").strip()[:40] + "."})
    result = {"sha": hashlib.sha256(data).hexdigest()[:32], "dhash": "", "flags": flags}
    if Image is not None:
        try:
            with Image.open(io.BytesIO(data)) as image:
                gray = image.convert("L").resize((9, 8))
                pixels = list(gray.getdata())
            bits = 0
            for row in range(8):
                for col in range(8):
                    bits = (bits << 1) | (pixels[row * 9 + col] > pixels[row * 9 + col + 1])
            result["dhash"] = f"{bits:016x}"
        except Exception:
            pass
    return result


def scam_signals(text: str) -> list[str]:
    return [message for pattern, message in SCAM_PATTERNS if re.search(pattern, text or "")]


def _hamming(a: str, b: str) -> int:
    return bin(int(a, 16) ^ int(b, 16)).count("1")


def build_trust(items: list[dict], details: dict, photos: dict) -> dict:
    """Per-listing trust summary from detail rows, photo scans and the whole listing set.

    items: listing dicts with url, district, kind, priceHuf, areaM2, description.
    details: url -> {checked_at, advertiser_key, advertiser_type, agency_name, error}
    photos: url -> list of {sha, dhash, flags}
    """
    by_key: dict[str, set] = {}
    for url, row in details.items():
        if row.get("advertiser_key"):
            by_key.setdefault(row["advertiser_key"], set()).add(url)
    sha_index: dict[str, set] = {}
    dhash_list = []
    for url, scans in photos.items():
        for scan in scans:
            sha_index.setdefault(scan["sha"], set()).add(url)
            if scan.get("dhash"):
                dhash_list.append((scan["dhash"], url))
    per_m2: dict[tuple, list] = {}
    for item in items:
        if item.get("priceHuf") and item.get("areaM2") and item.get("district"):
            per_m2.setdefault((item["district"], item.get("kind")), []).append(item["priceHuf"] / max(float(item["areaM2"]), 1))
    text_index: dict[str, set] = {}
    for item in items:
        key = re.sub(r"\W+", " ", (item.get("description") or "").casefold())[:220].strip()
        if len(key) >= 120:
            text_index.setdefault(key, set()).add(item["url"])
    by_url = {item["url"]: item for item in items}

    out = {}
    for item in items:
        url = item["url"]
        detail = details.get(url) or {}
        signals = []
        own_key = detail.get("advertiser_key", "")
        kind = detail.get("advertiser_type") or "unknown"
        count = len(by_key.get(own_key, ())) if own_key else 0
        if count >= 8 and kind != "agency":
            signals.append({"level": "caution", "text": f"Ugyanettől a hirdetőtől {count} hirdetés van a gyűjtésben, mégsem irodaként hirdet."})
        for message in scam_signals(item.get("description", "")):
            signals.append({"level": "warning", "text": message})
        samples = per_m2.get((item.get("district"), item.get("kind")), [])
        if len(samples) >= 5 and item.get("priceHuf") and item.get("areaM2"):
            median = statistics.median(samples)
            ratio = item["priceHuf"] / max(float(item["areaM2"]), 1) / median
            if ratio < 0.55:
                signals.append({"level": "caution", "text": f"Az m²-ár {round((1 - ratio) * 100)}%-kal a kerületi medián alatt van ({len(samples)} hirdetés alapján)."})
        key = re.sub(r"\W+", " ", (item.get("description") or "").casefold())[:220].strip()
        twins = [u for u in text_index.get(key, ()) if u != url] if len(key) >= 120 else []
        foreign_twins = [u for u in twins if by_url.get(u, {}).get("district") != item.get("district")]
        if foreign_twins:
            signals.append({"level": "warning", "text": f"Ugyanez a leírás {len(foreign_twins)} másik, más helyszínű hirdetésben is szerepel."})
        scans = photos.get(url, [])
        reused_place, reused_other, reused_same, reused_maybe = set(), set(), set(), set()
        for scan in scans:
            matches = set(sha_index.get(scan["sha"], ())) - {url}
            if scan.get("dhash"):
                matches |= {u for h, u in dhash_list if u != url and _hamming(h, scan["dhash"]) <= 6}
            for other in matches:
                other_key = (details.get(other) or {}).get("advertiser_key", "")
                other_place = by_url.get(other, {}).get("district")
                if own_key and other_key == own_key:
                    reused_same.add(other)
                elif other_place and item.get("district") and other_place != item.get("district"):
                    reused_place.add(other)  # same photo advertised somewhere else: classic copy scam
                elif own_key and other_key:
                    reused_other.add(other)  # same place, two different advertisers
                else:
                    reused_maybe.add(other)  # likely the same flat on another portal
            for flag in scan.get("flags", []):
                if flag not in signals:
                    signals.append(flag)
        if reused_place:
            signals.append({"level": "warning", "text": f"A fotók közül néhány {len(reused_place)} más helyszínű hirdetésben is megjelenik."})
        if reused_other:
            signals.append({"level": "caution", "text": f"Ugyanezek a fotók {len(reused_other)} másik hirdető azonos helyszínű hirdetésében is szerepelnek: lehet több közvetítő, de másolt hirdetés is."})
        if reused_maybe:
            signals.append({"level": "info", "text": f"Ugyanezek a fotók {len(reused_maybe)} másik, azonos helyszínű hirdetésben is szerepelnek (valószínűleg ugyanaz a lakás más portálon)."})
        if reused_same:
            signals.append({"level": "info", "text": f"A hirdető ugyanezeket a fotókat {len(reused_same)} másik hirdetésében is használja."})
        if any(s["level"] == "warning" for s in signals):
            level = "warning"
        elif any(s["level"] == "caution" for s in signals):
            level = "caution"
        elif not detail.get("checked_at") or detail.get("error"):
            level = "unchecked"
        else:
            level = "ok"
        out[url] = {
            "level": level, "signals": signals[:12], "advertiserType": kind,
            # Agents' personal names stay private; only company-like names are shown.
            "agencyName": company_name(detail.get("agency_name", "")) if kind == "agency" else "",
            "advertiserListings": count, "photosChecked": len(scans),
            "perceptualHash": any(s.get("dhash") for s in scans),
            "detailError": detail.get("error", ""), "checkedAt": detail.get("checked_at", 0),
        }
    return out
