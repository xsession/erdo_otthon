# 3. Find a home

This tutorial walks through using the **Találatok** (Results) tab: reading a card, tightening the filters, checking the neighbourhood, and keeping track of your shortlist. It applies equally to the Android app, the Docker web app and the snapshot.

## Read a result card

Each card shows the title, price, area, rooms, district and source, plus a status badge:

| Badge | Meaning |
| --- | --- |
| **Igazolt feltételek** (verified) | A *rental* with known area, rooms and rent inside your filters, a forest with walking minutes **and** written evidence, and an "active" verification made within the last 7 days. |
| **Tisztázandó** (to be clarified) | Something is unknown or unchecked. This is the normal state for portal results. |
| **Nem felel meg** (does not match) | A *known* value breaks a filter (rent too high, area or rooms too small). |

!!! info
    Nearly every portal listing will be *Tisztázandó*: portals do not publish forest walking distance, and "still active" must be re-verified by you. That is deliberate — see [Match status](../theory/match-status.md).

Below the headline, the card also shows:

- **Location line** — says whether the place is an exact point, a street, or the whole district/town (dashed area).
- **Details** — heating, air conditioning, furnishing, storage, terrace/balcony, garden view. A blank means *unknown*, not "no".
- **Nearby** — the nearest three BKK stops and shops, with straight-line distances.
- **Police map events** — a 1 km count, a monthly chart for the last year, and a three-month trend comparison.
- **Hirdető és fotók** (advertiser and photos) — scam and photo-reuse signals (web version). See [Advertiser and photo checks](../theory/trust-checks.md).

## Tune the filters

1. Open the filter panel under the search box.
2. Set **minimum area** (default 60 m²), **minimum rooms** (default 2.5), **maximum monthly rent** (default 250 000 Ft), and optionally heating, air conditioning, furnished, storage, terrace and garden view.
3. Decide about *Ismeretlen adatokkal rendelkező hirdetéseket is mutasson* (show listings with unknown data). On (default): a listing with an unknown feature stays visible. Off: only explicit values pass.
4. Filters are saved on the device. **Alapértékek visszaállítása** resets them.

!!! tip "Why a filter can't find more"
    Filters only narrow what was *collected*. The three bundled Költözzbe searches already carry their own 60 m² / three-room / price caps in the URL, so lowering the local minimum will not retrieve listings those URLs excluded. If the count says all stored listings are hidden by filters, use the one-tap reset.

You can also filter by status (*Ellenőrzött* / *Tisztázandó*), by kind (*Kiadó* rent / *Eladó* sale), and by Facebook group.

## Check the neighbourhood

- Press the map button on a card, or open **Térkép**. Markers are your located listings; click one to see nearby stops (blue) and shops (orange).
- Each card has a **neighbourhood mini-map** (listing, 1 km ring, stops, shops) and a **Budapest context map**. They load when the card scrolls into view.
- Open the police event map from a card to see dated points within 1 km (up to the 500 most recent; the total shown is uncapped).

Read the precision label. A dashed rectangle means the listing was only placed to a district or neighbourhood; the circle is centred on the area, **not** the property.

## Keep a shortlist

- **Mentés** saves a card to **Mentettek**.
- **Nem érdekel** hides it from results and saved cards. The choice survives refreshes. Restore it from *Mentettek → Nem érdekelként elrejtett hirdetések*.
- Open the original advert (the card's link) and **verify it is still live** before acting.

## Add a listing yourself

Use **+ Hirdetés** (web) or share a URL to the app (Android). Only the URL is required; fill in whatever you know, including `latitude`/`longitude` if the advert states it. Facebook post URLs can be assigned to a saved group. The app does not infer unsupported facts from the URL.

## Next

[Add a feed source →](04-add-a-source.md)
