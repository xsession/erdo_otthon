# Match status

Each listing gets one of three statuses, computed **in the UI** from the record and your current filters (`status()` in `app.js`; covered by `tests/filter.test.cjs`). The status is separate from *visibility* (`passesFilters`), which only decides whether a card is shown.

## Verified — *Igazolt feltételek*

All of the following must hold:

1. `kind` is **rent**.
2. `areaM2` and `rooms` are **known** and meet the minimums (defaults 60 m², 2.5 rooms).
3. `priceHuf` is **known** and at or under the maximum rent (default 250 000 Ft).
4. A forest is named **and** `forestWalkMinutes` is a number **and** `forestEvidence` is non-empty.
5. `activeVerifiedAt` is a valid timestamp **within the last 7 days** (and not more than an hour in the future).
6. Every amenity filter you set passes **strictly** — an unknown value does *not* pass here, even if "show unknown" is on.

## Excluded — *Nem felel meg*

Not verified, and a **known** value contradicts a filter: rent above the maximum, area below the minimum, or rooms below the minimum. Unknown values never exclude.

## To be clarified — *Tisztázandó*

Everything else. Typical causes: no forest evidence, stale or missing `activeVerifiedAt`, unknown area/rooms/rent, or any **sale** listing.

```mermaid
flowchart TD
    A[Listing] --> B{Rent, known area, rooms, price<br/>all within filters?}
    B -- no --> X{A known value<br/>breaks a filter?}
    X -- yes --> E[Nem felel meg]
    X -- no --> R[Tisztázandó]
    B -- yes --> F{Forest minutes<br/>+ evidence?}
    F -- no --> R
    F -- yes --> G{Active verified<br/>≤ 7 days ago?}
    G -- no --> R
    G -- yes --> H{Amenity filters<br/>strictly pass?}
    H -- no --> R
    H -- yes --> V[Igazolt feltételek]
```

## Why sale listings stay in review

Loan eligibility is unknown to the app, so a sale can never be "verified". For sales you may enter an assumed **cash contribution**; the card then shows an informational monthly payment using **3 % over 25 years** and flags whether the principal is within a **50 M Ft** ceiling and the payment within the 250 000 Ft monthly frame. It is an estimate, not proof of eligibility.

## Visibility vs. status

`passesFilters` hides cards that fail your filters. With **show unknown data** on (default), a missing value passes; with it off, a missing value hides the card. The counters on the results screen, and the *no listings match — reset* message, are computed from visibility.

## Android notifications use a stricter, fixed rule

`MonitorJob.matches()` runs when a **new** listing is stored, independent of the on-screen filters:

- rent; numeric price ≤ 250 000, area ≥ 60, rooms ≥ 2.5;
- a forest name, numeric walking minutes and non-empty evidence;
- `activeVerifiedAt` an ISO offset timestamp not older than 7 days and not more than an hour ahead.

If at least one new listing matches, a notification is posted (channel `newhomes`, "N új erdőközeli bérlemény"). Because portals don't provide forest evidence, in practice notifications come from **feeds that do** — typically a Hermes JSON endpoint.
