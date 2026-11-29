# Neighbourhood context data

Three layers give each located listing some local context. **All three are bundled snapshots**, read from disk into memory at start-up; no per-listing external lookup is made (except the map tiles your browser loads and the police layer's optional Android refresh).

| Layer | File | Source | Licence | Snapshot |
| --- | --- | --- | --- | --- |
| Public transport | `budapest-nearby.tsv.gz` | BKK GTFS `budapest_gtfs.zip` | CC BY 4.0 | feed `2852.20261117`, published 2026-11-16, valid to 2027-01-01 |
| Shops | `budapest-nearby.tsv.gz` | OpenStreetMap via one Overpass bbox query | ODbL | 2026-11-17 |
| Police events | `budapest-crime-365.csv.gz` | Rendőrségi Térképtár, layer `CRIME_365_ALL_CRIME` | source attribution required | downloaded 2026-11-17; events 2025-11-16 → 2026-10-17 |
| District/town areas | `web/places.tsv` | OSM Nominatim | ODbL | 2026-11-28 |

The data box covers 47.3–47.7 N, 18.8–19.4 E (Budapest and its immediate surroundings). Listings outside it get no context panels.

## Spatial index

`Catalog` buckets every point into a **0.01° grid cell** (`floor(lat·100), floor(lon·100)`). A query looks at the 5×5 neighbouring cells and then computes exact **haversine** distances. This keeps each listing lookup to a few hundred distance calculations instead of scanning the whole dataset.

## Transit and shops

- **Radius:** 1 km for BKK stops, 1.2 km for shops.
- **Result:** nearest stops de-duplicated by name (up to 5 kept for the map, 3 shown), with route names merged from same-named stops within 250 m of each other; nearest shops (up to 5 kept, 3 shown).
- **Shop types:** supermarket, convenience, grocery, greengrocer, bakery, butcher, mall.
- **Caveat:** distances are straight lines, not walking routes, and a nearby stop says nothing about service frequency. The UI links to the BKK route planner and OSM to check current conditions. The app warns when the GTFS validity date passes.

## Police point map

For a listing at `(lat, lon)`:

- Events within **1 km** and within the last **364 days** are counted, in total and by category (11 categories such as *Lopás*, *Lakásbetörés*, *Gépkocsilopás / önkényes elvétel*).
- A **monthly series** is built from the first month in the window to the month of the newest event.
- The **trend** compares the last two complete three-month periods: more than +10 % = *emelkedő*, below −10 % = *csökkenő*, otherwise *nagyjából változatlan*. With fewer than six complete months, *nincs elég adat*.
- If the newest event is more than **60 days** old the summary is flagged **stale** and the UI withholds the interpretation.
- The map view returns the **500 most recent** points; the displayed total stays uncapped.
- Android additionally tries to refresh the 365-day layer at most once per seven days after the bundle ages; a failed refresh keeps the last snapshot.

!!! warning "How to read it"
    These are published point-map records, not a complete crime census, not a population-adjusted rate, and not a safety score. Reporting delay and an approximate listing coordinate both limit local interpretation. For listings placed only by area, the summary is centred on the area, not the property, and is labelled so.

## Refreshing the bundled snapshots

The `.gz` files are plain text with a `#`-prefixed metadata header (`bkk_feed`, `valid_to`, `osm_retrieved`, or `first`/`last`/`retrieved` for crime). The tests `tests/nearby-snapshot.test.py` and `tests/crime-snapshot.test.py` verify their format and coverage. Replace the file, update the header, and run the tests; the server picks up the new metadata automatically.
