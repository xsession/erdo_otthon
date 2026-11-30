# 1. Try the public snapshot

The quickest way to see ErdőOtthon is the read-only static snapshot published on GitHub Pages. Nothing to install, no password.

## Steps

1. Open the GitHub Pages site: [xsession.github.io/erdo_otthon](https://xsession.github.io/erdo_otthon/) (for a fork: `https://<owner>.github.io/erdo_otthon/`).
2. The banner at the top shows *Statikus pillanatkép · frissítve: …* — the time of the last automatic build. The workflow rebuilds it every six hours.
3. You land on **Találatok** (Results). Scroll the cards, or type a district, forest or street in the search box.
4. Open **Térkép** (Map) to see all located listings. Click a marker to show its nearby stops (blue) and shops (orange).
5. Try **Mentés** (save) on a card, then open **Mentettek** (Saved). Reload the page: it is still there.

## What is different from the full app

| Feature | Snapshot | Docker / Android |
| --- | --- | --- |
| Browse, filter, map, police points | ✅ | ✅ |
| Save and hide listings | ✅ in *your browser only* (`localStorage`) | ✅ stored in the app database |
| Add sources, import posts, refresh now | ❌ read-only | ✅ |
| Facebook group posts | ❌ never published | ✅ (private) |
| Notifications | ❌ | ✅ Android |

!!! note
    Saved/hidden choices on the snapshot are per browser and per device. Clearing site data removes them. For a list that survives and is shared, continue with [Run your own server](02-run-with-docker.md).

## Next

[Run your own server →](02-run-with-docker.md) or [learn to read a result card →](03-find-a-home.md)
