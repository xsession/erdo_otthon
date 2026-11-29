/* Browser adapter for the Android app's Native bridge. */
(function () {
  const API = "/api";
  let refreshPolling = false;
  const wait = ms => new Promise(resolve => setTimeout(resolve, ms));

  async function getState() {
    const response = await fetch(API + "/state", { credentials: "same-origin" });
    const body = await response.json();
    if (!response.ok) throw new Error(body.error || "Nem sikerült betölteni az adatokat.");
    if (window.receiveState) window.receiveState(body);
    return body;
  }

  async function post(action, payload = {}) {
    const response = await fetch(API + "/action", {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ action, ...payload })
    });
    const body = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(body.error || ("A művelet nem sikerült (" + response.status + ")."));
    if (body.message && window.NativeEvent) window.NativeEvent("busy", body.message);
    await getState();
    if (action === "refresh") pollWhileRefreshing();
    return body;
  }

  async function pollWhileRefreshing() {
    if (refreshPolling) return;
    refreshPolling = true;
    try {
      for (let attempt = 0; attempt < 36; attempt++) {
        await wait(5000);
        const state = await getState();
        if (!state.refreshing) break;
      }
    } catch (error) {
      if (window.NativeEvent) window.NativeEvent("error", error.message);
    } finally {
      refreshPolling = false;
    }
  }

  function call(action, payload) {
    post(action, payload).catch(error => {
      if (window.NativeEvent) window.NativeEvent("error", error.message);
    });
  }

  window.Native = {
    ready() {
      getState().then(state => { if (state.refreshing) pollWhileRefreshing(); })
        .catch(error => window.NativeEvent && window.NativeEvent("error", error.message));
    },
    getState() {
      getState().catch(error => window.NativeEvent && window.NativeEvent("error", error.message));
    },
    addSource(raw) { call("addSource", { raw }); },
    addFacebookGroup(raw) { call("addFacebookGroup", { raw }); },
    importFacebookPosts(raw) { call("importFacebookPosts", { raw }); },
    removeSource(id) { call("removeSource", { id }); },
    setEnabled(id, enabled) { call("setEnabled", { id, enabled }); },
    toggleSaved(url) { call("toggleSaved", { url }); },
    ignoreListing(url) { call("ignoreListing", { url }); },
    restoreListing(url) { call("restoreListing", { url }); },
    addManual(raw) { call("addManual", { raw }); },
    refreshLocation(url) { call("refreshLocation", { url }); },
    refresh() { call("refresh"); },
    crimeMap(url) {
      fetch(API + "/crime-map?url=" + encodeURIComponent(url), { credentials: "same-origin" })
        .then(async response => {
          const body = await response.json();
          if (!response.ok) throw new Error(body.error || "Nem sikerült betölteni a térképadatot.");
          window.NativeEvent && window.NativeEvent("crimeMap", JSON.stringify(body));
        })
        .catch(error => window.NativeEvent && window.NativeEvent("error", error.message));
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

  window.setInterval(() => {
    if (!refreshPolling && document.visibilityState === "visible") getState().catch(() => {});
  }, 60000);
})();
