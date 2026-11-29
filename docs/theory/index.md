# Theory of operation

This section explains **how ErdőOtthon works and why it makes the choices it does**. Read it when a listing is placed somewhere unexpected, labelled *Tisztázandó* when you expected a match, or when you want to extend the code.

## The guiding principle

> **Never present an inference as a fact.**

Almost every design decision follows from this. A portal card rarely states walking distance to a forest, whether the flat is still available, or whether it has a storage room. So the system keeps three distinct states for every attribute — *known true*, *known false*, *unknown* — and carries the unknown through filters, badges, maps and notifications instead of defaulting it.

Concretely:

- Missing area/rooms/rent → *needs review*, never a silent match.
- A feature is negative only when the text **says** so ("klíma nélkül"), never because it wasn't mentioned.
- A location is labelled with its **precision** (portal point, geocoded house number, street, whole area), and context summaries are computed for the location actually known.
- A failed fetch is a **source error**, never a successful empty search, and never erases stored listings.

## Reading order

| Page | Question it answers |
| --- | --- |
| [Architecture](architecture.md) | What are the pieces and how do they talk? |
| [Sources and refresh cycle](refresh-cycle.md) | How do listings get in, and when? |
| [Normalisation](normalisation.md) | How does raw HTML/RSS/JSON become one listing record? |
| [Locating a listing](location.md) | How does a listing get a point or area on the map? |
| [Match status](match-status.md) | When is a listing *verified*, *to be clarified*, or *excluded*? |
| [Neighbourhood context data](context-data.md) | Where do stops, shops and police points come from? |
| [Advertiser and photo checks](trust-checks.md) | How are scam and photo-reuse signals produced? |
| [Storage](storage.md) | What is persisted, and how are updates merged? |
| [Security model](security.md) | What is the server defending against? |
| [Android internals](android.md) | How does the phone app differ? |
| [Static snapshot](static-snapshot.md) | How does the GitHub Pages build work? |
