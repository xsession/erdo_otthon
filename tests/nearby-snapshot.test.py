import gzip
from collections import Counter
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "app/src/main/assets/budapest-nearby.tsv.gz"
counts = Counter()
with gzip.open(path, "rt", encoding="utf-8") as stream:
    header = stream.readline()
    assert "bkk_feed=2852.20261117" in header
    assert "osm_retrieved=2026-11-17" in header
    for line in stream:
        kind, latitude, longitude, name, detail = line.strip().split("\t", 4)
        assert kind in {"T", "S"} and name and detail
        assert 47.3 <= float(latitude) <= 47.7 and 18.8 <= float(longitude) <= 19.4
        counts[kind] += 1
assert counts["T"] > 5000 and counts["S"] > 3000
print(f"BKK megállók: {counts['T']}, OSM üzletek: {counts['S']}")
