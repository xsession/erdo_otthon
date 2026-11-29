# Advertiser and photo checks

Implemented in `web/trust.py` and driven by `WebApp.check_details`/`apply_trust`. **Web version only.** It produces *signals*, never a score, and "no warning signs" never means "genuine".

## What is collected

For each listing from an automatic source (not `manual` or `facebook`), after a refresh:

1. The portal **detail page** is downloaded (3 at a time, ≤ `DETAIL_LIMIT_PER_REFRESH` per refresh, never-checked listings first and newest first; failed pages retried after 6 h, others after 7 days).
2. A per-portal parser extracts the **advertiser name and type** (`private`, `agency`, `unknown`) for Költözzbe, Otthontérkép, Albérlet.hu, megveszLAK and Ingatlanok.hu, and the **photo URLs** with dedicated patterns for Költözzbe, Otthontérkép, Albérlet.hu and megveszLAK (every other portal falls back to the page's `og:image`). Different sizes of the same photo are collapsed.
3. Up to `PHOTOS_PER_LISTING` (6) photos are downloaded (≤ 6 MB each) and scanned **once** — known photo URLs are skipped.

### Privacy by construction

Only an **anonymous key** (`sha256(portal|normalised name)[:16]`) is stored for advertisers. A **company** name is kept and shown; personal names (private advertisers, agents) are not stored or published. For labels like "X Ingatlan – Agent Name" only the company part survives.

## Photo scan

`scan_image` examines the file's metadata and content:

| Check | Level |
| --- | --- |
| IPTC `DigitalSourceType` says trained-algorithmic media / composite | warning |
| AI-generator names in metadata (Midjourney, DALL·E, Stable Diffusion, SDXL, Firefly, Flux, …) | warning |
| Stable Diffusion `parameters` text chunk in a PNG | warning |
| C2PA content-credentials present | info |
| Editor traces (Photoshop, Lightroom, Snapseed, GIMP, Canva, …) | info |

Each photo also gets an exact hash (SHA-256) and, **if Pillow is installed**, a 64-bit **difference hash** (dHash: 9×8 grayscale, compare neighbours). Two photos are "the same" when their SHA matches or their dHashes differ in ≤ 6 bits — which survives recompression and resizing. The Docker image has no Pillow, so only byte-identical photos match there; the GitHub Actions build installs it.

## Cross-listing analysis

`build_trust` looks at the whole collection:

| Signal | Condition | Level |
| --- | --- | --- |
| Scam phrase in the text | Deposit before viewing; "I'm abroad"; courier/post key hand-over; Western Union / crypto / Paysafe; off-platform Airbnb/Booking payment; e-mail/WhatsApp only | warning |
| Same description elsewhere | First ~220 normalised characters (≥ 120 long) identical in a listing in a **different** district | warning |
| Photo reused at another location | Matching photo in a listing in a different district | warning |
| Photo shared by two advertisers at the same place | Different advertiser keys, same district | caution |
| Implausibly cheap | €/m² below **55 %** of the district's median for that kind (needs ≥ 5 comparable listings) | caution |
| Prolific private advertiser | ≥ 8 listings in the collection under one advertiser not classified as an agency | caution |
| Photo shared across portals | Same place, advertiser unknown | info |
| Advertiser reuses own photos | Same advertiser key | info |

## Overall level

`warning` if any signal is a warning → else `caution` → else `unchecked` (detail page not fetched or failed) → else `ok`. At most 12 signals are kept per listing.

!!! danger "Limits"
    Whether a photo is AI-made or edited cannot be reliably measured with free tools, and portals usually strip metadata. A clean result is **not** evidence the advert is real. Do not transfer money before a viewing.
