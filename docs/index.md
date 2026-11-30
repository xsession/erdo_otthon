# ErdőOtthon

ErdőOtthon ("forest home") is a shared finder for homes close to forests in and around Budapest. It collects public listings from property portals and feeds, removes duplicates, extracts what the advert actually says, puts each listing on a map with neighbourhood context, and tells you — honestly — which conditions are **verified** and which still need a human check.

!!! tip "Open the app"
    The live, read-only snapshot runs at **[xsession.github.io/erdo_otthon](https://xsession.github.io/erdo_otthon/)**. This documentation is published next to it under `/docs/`.

It ships in three forms that share one user interface:

| Form | Where it runs | Data | Good for |
| --- | --- | --- | --- |
| **Android app** | Your phone (`hu.codelayer.foresthome`) | Private SQLite on the device | Background polling, notifications, sharing a post into the app |
| **Docker web app** | Your own server or laptop | SQLite in a Docker volume | A household sharing one list, closed Facebook group import |
| **GitHub Pages snapshot** | GitHub, rebuilt every 6 hours | Read-only JSON | Looking at the current public results with no setup |

## What it will and will not do

- It **does** poll public listing pages from Költözzbe, ingatlan.com, Zenga, Jófogás, megveszLAK, Albérlet.hu, Otthontérkép and Ingatlanok.hu, plus any HTTPS RSS/Atom or JSON feed you add.
- It **does** locate listings (exact point, street, or whole-district area), show nearby BKK public transport and shops, and summarise official police point-map events around them.
- It **does** flag common rental-scam signals and reused photos — as signals, not a score.
- It **does not** scrape Facebook Marketplace or private groups. You import individual posts yourself (share link, or a bookmarklet you run in your own logged-in browser).
- It **never** guesses a forest distance, a negative amenity, or whether an advert is still live. Unknown stays unknown.

!!! warning "Verification is yours"
    A successfully downloaded result page does not prove a home is still available or close to a forest. Built-in results are labelled **Tisztázandó** ("to be clarified") until forest walking distance and active status are checked. Never transfer money before viewing.

## Where to go next

- **New here?** Start with the [tutorials](tutorials/index.md) — from a zero-install look at the public snapshot to running your own server.
- **Want to know why a listing is placed or labelled the way it is?** Read the [theory of operation](theory/index.md).
- **Looking up a setting, an endpoint or the feed JSON?** See the [reference](reference/configuration.md).
- **Hacking on the code?** See [Development](development.md).

## Language note

The user interface and its status messages are in Hungarian. This documentation is in English and quotes the Hungarian UI labels where you need to recognise them (for example *Találatok* = Results, *Térkép* = Map, *Források* = Sources, *Mentettek* = Saved).
