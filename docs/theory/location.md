# Locating a listing

A map pin that looks precise but isn't is worse than no pin. Placement therefore follows a strict **precedence ladder**, and every result carries a `locationPrecision` and a human-readable `locationLabel` explaining how it was obtained.

## The ladder (web)

```mermaid
flowchart TD
    A[Listing] --> B{Source gave coordinates<br/>inside region box?}
    B -- yes --> P["point — source point<br/>(portal or Hermes/manual)"]
    B -- no --> C[resolve_place:<br/>district / town / street from text]
    C --> E{Street found?}
    E -- yes --> G[Nominatim lookup<br/>cache → validate in area]
    G -- hit, with house number --> H["point — house-number estimate"]
    G -- hit, no number --> I["street — street estimate"]
    G -- miss / disabled --> D
    E -- no --> D{Known named<br/>neighbourhood?<br/>Csillaghegy}
    D -- yes --> N["area — neighbourhood bounds"]
    D -- no --> J{District or town<br/>in places.tsv?}
    J -- yes --> K["area — whole district/town"]
    J -- no --> L[unlocated]
```

| Precision | Shown as | Meaning |
| --- | --- | --- |
| `point` | Pin | Source-supplied point, or a geocoded address *with* a house number (labelled as an estimate) |
| `street` | Pin | Geocoded street, house number unknown |
| `area` | Dashed rectangle | Only a district, town or named neighbourhood is known; the centre is the rectangle's centre, **not** the property |
| *(none)* | Message | No usable place; counted below the map, no fabricated pin |

## Reading the place from text

`resolve_place` looks at the district, address and title first, then the first 600 characters of the description:

- **District:** Roman (*XVII.*) or Arabic (*17. ker.*) numbers, canonicalised to `Budapest XVII. kerület`.
- **Town:** one of the ~50 nearby towns in `places.tsv` — e.g. Vecsés, Gyál, Üllő, Gyömrő, Monor, Pécel, Maglód, Gödöllő, Dunakeszi, Budaörs, Érd, Szentendre. Suffix forms are handled, but *Üllői út* is not mistaken for the town Üllő.
- **Street:** a name ending in a street-type word (*utca, út, tér, körút, sétány, köz, sor, dűlő, lépcső, …*), with house number if present. Generic words (*kiadó, lakás, albérlet, ker.* …) are never taken as a street.
- Rákosliget, Rákoscsaba, Rákoshegy and Rákoskert are recognised as XVII. kerület neighbourhoods; Csillaghegy/Csillag-hegy has its own bounds (it is **not** labelled with the broad III. district polygon).

## Geocoding

When a street was found, the server asks **OSM Nominatim** (or `GEOCODER_URL`):

- **Rate:** one request per 1.1 s, serialised under a lock, regardless of how many threads exist.
- **Budget:** at most `GEOCODE_LIMIT_PER_REFRESH` lookups per refresh (default 120).
- **Cache:** results — including misses — go in the `geocode_cache` table. A hit is reused indefinitely; a miss is retried after **30 days**.
- **Validation:** the candidate must lie inside the listing's district/town bounding box (± 0.005°). This rejects "same street name in another district". Candidates outside the region box are dropped.
- **Kill switch:** `GEOCODE=false` disables all lookups; listings fall back to area placement.

A neighbourhood-bounds placement is only the first fallback: if a street is also present, a successful geocode upgrades it to `street`/`point`.

Because placement is **recomputed from text** on every refresh (cached lookups are free), improving the parser fixes old listings without re-fetching them. Source-supplied points are the exception and are preserved.

## Where context data applies

Police, BKK and shop summaries need a point inside the **data box** (47.3–47.7 N, 18.8–19.4 E). Outside it — e.g. Monor — those panels are simply absent. For `area` listings the summaries are computed at the area centre and labelled as such: they cannot say anything about the unknown property.

## Android

Android uses the **device geocoder** (`android.location.Geocoder`) via `LocationResolver`, keeps results cached per address, and runs it *after* listings are shown so retrieval never waits on geocoding. Existing unlocated portal listings are retried on launch (up to 20 per launch, 12 h cooldown per listing), and the card has a per-listing reload button. A conflicting or absent place name is never silently treated as a precise location.
