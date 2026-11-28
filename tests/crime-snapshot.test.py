import gzip
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "app/src/main/assets/budapest-crime-365.csv.gz"
with gzip.open(path, "rt", encoding="utf-8") as stream:
    header = stream.readline()
    assert "retrieved=2026-11-17" in header
    count = 0
    earliest, latest = "9999.99.99", "0000.00.00"
    for line in stream:
        lat, lon, date, category = line.strip().split(",")
        assert 47.3 <= float(lat) <= 47.7 and 18.8 <= float(lon) <= 19.4
        assert 0 <= int(category) < 11
        earliest, latest = min(earliest, date), max(latest, date)
        count += 1
assert count > 40_000
assert f"first={earliest}" in header and f"last={latest}" in header
print(f"{count} police points checked, {earliest}–{latest}")
