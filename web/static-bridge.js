/* Read-only Native bridge for the GitHub Pages snapshot (replaces bridge.js in the static build). */
(function () {
  const STORE_KEY = "erdo-otthon-static-choices";
  const READ_ONLY = "A GitHub Pages változat csak olvasható pillanatkép; ez a művelet a Docker/Android változatban érhető el.";
  let snapshot = null;

  function choices() {
    try {
      const value = JSON.parse(localStorage.getItem(STORE_KEY) || "{}");
      return { saved: value.saved || {}, ignored: value.ignored || {} };
    } catch (_) {
      return { saved: {}, ignored: {} };
    }
  }

  function storeChoices(value) {
    try { localStorage.setItem(STORE_KEY, JSON.stringify(value)); } catch (_) { /* private mode */ }
  }

  function event(name, value) { if (window.NativeEvent) window.NativeEvent(name, value); }

  function publish() {
    if (!snapshot || !window.receiveState) return;
    const own = choices();
    window.receiveState(Object.assign({}, snapshot, {
      listings: snapshot.listings.map(x => Object.assign({}, x, { saved: !!own.saved[x.url], ignored: !!own.ignored[x.url] }))
    }));
  }

  async function load() {
    const response = await fetch("data/state.json", { cache: "no-cache" });
    if (!response.ok) throw new Error("Nem sikerült betölteni a pillanatképet (" + response.status + ").");
    snapshot = await response.json();
    publish();
    const at = snapshot.static && snapshot.static.generatedAt;
    if (at) event("busy", "Statikus pillanatkép · frissítve: " + new Date(at).toLocaleString("hu-HU") + " · a mentések ebben a böngészőben maradnak.");
  }

  function toggle(kind, url, value) {
    const own = choices();
    if (value === undefined) value = !own[kind][url];
    if (value) own[kind][url] = true; else delete own[kind][url];
    storeChoices(own);
    publish();
  }

  async function sha256Name(text) {
    const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
    return Array.from(new Uint8Array(digest)).map(b => b.toString(16).padStart(2, "0")).join("").slice(0, 32);
  }

  const readOnly = () => event("error", READ_ONLY);

  window.Native = {
    ready() { load().catch(error => event("error", error.message)); },
    getState() { if (snapshot) publish(); else load().catch(error => event("error", error.message)); },
    addSource: readOnly,
    addFacebookGroup: readOnly,
    removeSource: readOnly,
    setEnabled: readOnly,
    addManual: readOnly,
    refreshLocation: readOnly,
    refresh() { load().catch(error => event("error", error.message)); },
    toggleSaved(url) { toggle("saved", url); },
    ignoreListing(url) { toggle("ignored", url, true); },
    restoreListing(url) { toggle("ignored", url, false); },
    crimeMap(url) {
      sha256Name(url)
        .then(name => fetch("data/crime/" + name + ".json"))
        .then(async response => {
          if (response.status === 404) return { available: false, message: "Ehhez a hirdetéshez nincs térképi helyadat." };
          if (!response.ok) throw new Error("Nem sikerült betölteni a térképadatot.");
          return response.json();
        })
        .then(body => event("crimeMap", JSON.stringify(body)))
        .catch(error => event("error", error.message));
    },
    open(url) {
      try {
        const parsed = new URL(url, window.location.href);
        if (parsed.protocol === "https:" || parsed.protocol === "http:") {
          window.open(parsed.href, "_blank", "noopener,noreferrer");
        }
      } catch (_) { /* Invalid links are ignored. */ }
    }
  };
})();
