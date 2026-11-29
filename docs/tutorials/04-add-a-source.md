# 4. Add a feed source

Besides the built-in portal pages, you can follow any public **HTTPS RSS/Atom** or **JSON** feed. This is how a Hermes instance (or your own script) feeds listings in with real forest-distance evidence.

## Option A — add an existing feed

1. Open **Források** (Sources) and press **+ Adatfolyam hozzáadása**.
2. Fill in:
    - **Név** — any label, e.g. `Hermes lakásfigyelő`.
    - **HTTPS feed URL** — must be `https://`, on port 443, and resolve to a **public** host. `localhost`, `*.local` and private IP ranges are refused.
    - **Formátum** — *Hermes JSON* or *RSS / Atom*.
3. Save, then press **↻** to refresh. The source's status line reads `OK · N hirdetés · M új` or `Hiba: …`.

Use the checkbox beside a source to disable it, and the remove button to delete it **together with its listings**.

## Option B — publish a JSON feed yourself

Serve this from any HTTPS endpoint (an array, or an object with `listings`/`items`):

```json
{
  "listings": [
    {
      "url": "https://example.org/listing/123",
      "title": "XVI. kerület, háromszobás házrész",
      "kind": "rent",
      "priceHuf": 240000,
      "areaM2": 83,
      "rooms": 3,
      "terrace": true,
      "forest": "Cinkotai-kiserdő",
      "forestWalkMinutes": 12,
      "forestEvidence": "Pontos cím → erdőbejárat, térképes útvonal",
      "activeVerifiedAt": "2026-11-17T08:00:00+01:00"
    }
  ]
}
```

With `forestWalkMinutes` **and** a non-empty `forestEvidence`, the forest counts as verified; with a recent `activeVerifiedAt` the listing can reach **Igazolt feltételek** and (on Android) trigger a notification. The full field list is in the [feed format reference](../reference/feed-format.md).

## Verify it worked

```sh
curl -s https://example.org/feed.json | python3 -m json.tool | head
```

Then refresh and look at the status line. Common errors:

| Status | Cause |
| --- | --- |
| `A JSON feed listings vagy items tömböt vár.` | Root is neither an array nor an object with `listings`/`items`. |
| `Csak hitelesített HTTPS forrás engedélyezett.` | Not HTTPS, or credentials in the URL. |
| `A feed címe nem nyilvános kiszolgálóra mutat.` | Host resolves to a private/loopback address. |
| `Az adatfolyam meghaladja a 2 MB-os méretkorlátot.` | Feed larger than 2 MB. |
| `Ez az adatfolyam már szerepel a listában.` | Duplicate URL. |

!!! warning
    Only add endpoints you trust: their listing metadata is stored in your database and shown in the UI. The app stores no credentials for feeds.

## Next

[Import Facebook posts →](05-facebook-groups.md)
