# Normalisation

Whatever the input — a portal card, an RSS entry, a JSON object, a Facebook post — it passes through `normalize_listing()` and becomes one record with a fixed shape. This is where "what the advert actually says" is separated from "what we don't know".

## Required and cleaned fields

- **`url`** is mandatory, must be `http(s)`, must have a hostname and **must not contain credentials**. It is the listing's identity.
- Text fields are stripped of markup, control characters and excess whitespace, and length-limited (title 500, description 8000).

## Derived fields

| Field | How it is derived |
| --- | --- |
| `kind` | `rent`/`sale` if supplied; otherwise `sale` when the source URL or text contains *eladó*, else `rent` |
| `priceHuf` | Supplied value, else parsed from text: `Ft`, `E Ft`/`ezer` (×1 000), `M Ft`/`millió` (×1 000 000), with thousands separators |
| `areaM2` | Supplied, else first `NN m²`/`négyzetméter` in the text |
| `rooms` | Supplied, else `N szoba`, with `+ M fél` counting 0.5 each (`2 + 1 fél` → 2.5) |
| `district` | Supplied, else `Budapest <Roman|Arabic> ker.` pattern; else inferred from a known neighbourhood name |
| `forest` | Supplied, else a mention of a known forest (Farkas-erdő, Péterhalmi-erdő, Kamaraerdő, Cinkotai-kiserdő, Hűvösvölgy, Naplás-tó) |
| `heating` | Supplied enum, else keyword mapping: gas (*gáz, konvektor, cirkó*), district (*távfűtés*), electric, heat pump |

!!! warning "A mentioned forest is not a verified forest"
    Picking a forest name out of the text sets `forest` but **not** `forestWalkMinutes` or `forestEvidence`. Only the pair of those two makes the forest *verified* — see [Match status](match-status.md).

## Tri-state amenities

`airConditioning`, `furnished`, `storage`, `terrace`, `gardenView` are `true`, `false` or `null`:

- A JSON boolean in the input wins.
- Otherwise a phrase list decides — positive (*klímás, bútorozott, tárolóval, erkélyes, kertre néző*) or explicitly negative (*klíma nélkül, bútorozatlan, nincs tároló, nincs erkély, nem kertre néző*).
- **No match → `null`.** Silence never becomes "no".
- If both a negative and a positive phrase appear, the **negative wins** (`false`): a listing that says both "bútorozott" and "bútorozatlan" is treated as the more conservative case.

## Coordinates

Supplied `latitude`/`longitude` are kept only if inside the region box (47.15–47.85 N, 18.6–19.75 E, Budapest and its agglomeration). Otherwise they are discarded and the place is resolved from text — see [Locating a listing](location.md).

## Never inferred

Price, forest walking distance, and live status are never inferred from prose. `activeVerifiedAt` is only ever a **source assertion**, carried through unchanged and shown separately.

## Source-specific parsing

- **Költözzbe:** structured card fields (price, size, rooms, location, snippet). On Android the detail page adds the full description block, heating field and map coordinates.
- **Other portals:** a table maps each portal host to a card pattern (`listing-card`, `hirdetesopen`, `advert`, `card property`, `estate-list-item`, …). If none matches, a generic fallback collects same-site anchors whose path looks like a listing (`ingatlan`, `hirdetes`, `alberlet`, `/h123/`, a long numeric id), up to 100 per source.
- **RSS/Atom:** DTD/entity declarations are **rejected** (XML entity-expansion defence). Up to 500 items.
- **JSON:** up to 500 objects.
- **Facebook posts:** title is the first substantive line; price comes from `230e/hó` / `195k` / `220 000 Ft/hó` forms; "looking for a flat" posts are dropped.
