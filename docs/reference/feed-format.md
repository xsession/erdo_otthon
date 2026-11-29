# Feed format

An endpoint added as **Hermes JSON** must return UTF-8 JSON with HTTP 200. No authentication is stored or sent. The URL must be public HTTPS (see [Security model](../theory/security.md#outbound-fetching-ssrf-defence)) and the body at most 2 MB (web), up to 500 listings.

## Envelope

Either a bare array, or an object with a `listings` (or `items`) array:

```json
{ "listings": [ { "url": "https://example.org/listing/123", "…": "…" } ] }
```

## Example

```json
{
  "listings": [
    {
      "url": "https://example.org/listing/123",
      "title": "XVI. kerület, háromszobás házrész",
      "district": "XVI.",
      "kind": "rent",
      "priceHuf": 240000,
      "areaM2": 83,
      "rooms": 3,
      "heating": "gas",
      "airConditioning": true,
      "furnished": false,
      "storage": null,
      "terrace": true,
      "gardenView": null,
      "forest": "Cinkotai-kiserdő",
      "forestWalkMinutes": null,
      "forestEvidence": "",
      "activeVerifiedAt": "2026-11-17T08:00:00+01:00",
      "description": "Két szoba egymásból nyílik"
    }
  ]
}
```

## Fields

| Field | Type | Notes |
| --- | --- | --- |
| `url` | string | **Required.** `http(s)`, no credentials. Identity of the listing. (`link` accepted) |
| `title` | string | (`name` accepted) |
| `description` | string | (`summary`, `snippet` accepted). Analysed to fill gaps in area, rooms, heating and amenities |
| `district` | string | e.g. `XVI.` or `Budapest XVI. kerület` |
| `kind` | `"rent"` \| `"sale"` | Inferred from text/URL if absent |
| `priceHuf` | number | Monthly rent for `rent`; asking price for `sale` (`price` accepted) |
| `areaM2` | number | (`area` accepted) |
| `rooms` | number | Half rooms as `.5` |
| `heating` | `gas` \| `district` \| `electric` \| `heatpump` \| `other` \| null | Omitted/unknown → null |
| `airConditioning`, `furnished`, `storage`, `terrace`, `gardenView` | boolean \| null | **Never encode "not mentioned" as `false`.** Use `null` |
| `forest` | string | Forest name |
| `forestWalkMinutes` | number \| null | Required for *verified* forest |
| `forestEvidence` | string | Required (non-empty) for *verified* forest — e.g. how you measured |
| `activeVerifiedAt` | ISO-8601 timestamp with offset | Source's own assertion of liveness; shown separately, never fabricated |
| `latitude`, `longitude` | number | Optional point; must be inside 47.15–47.85 N, 18.6–19.75 E |
| `locationLabel`, `locationAddress`, `locationPrecision`, `locationBounds` | string | Optional placement hints |

## Semantics

- A forest is **verified** only if `forestWalkMinutes` **and** a non-empty `forestEvidence` are both supplied.
- Unknown area, rooms or rent is shown as *needs review*, never as a confirmed match.
- A confirmed rental match (and an Android notification) additionally requires `activeVerifiedAt` within the last **7 days**.
- Sale listings remain in review because loan eligibility is unknown. The UI can show an estimate from an assumed cash contribution (3 %, 25 years, 50 M Ft principal ceiling); it does not establish program eligibility.
- Re-sent listings are **merged**: non-empty new values overwrite, but omitted fields don't erase earlier ones. Your saved/hidden state is untouched.

## RSS/Atom

For `rss` sources only `link`, `title` and `description`/`summary` are used (up to 500 items); everything else comes from text analysis. Feeds with DTD or entity declarations are rejected.
