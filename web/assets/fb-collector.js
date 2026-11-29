/* ErdőOtthon Facebook group collector (bookmarklet source).
 * Runs only when the user clicks it on a Facebook group page they can already see.
 * Reads the posts currently loaded on that page (no scrolling, no requests, no login
 * handling) and copies them as JSON for the ErdőOtthon import box. */
(function () {
  var match = location.pathname.match(/^\/groups\/([A-Za-z0-9._-]+)/);
  if (!/(^|\.)facebook\.com$/.test(location.hostname) || !match) {
    alert("ErdőOtthon: nyiss meg egy Facebook-csoportot (facebook.com/groups/…), majd kattints újra a könyvjelzőre.");
    return;
  }
  var group = {
    url: "https://www.facebook.com/groups/" + match[1],
    name: (document.title || "").replace(/^\(\d+\)\s*/, "").replace(/\s*\|\s*Facebook.*$/i, "").trim()
  };
  var noise = /\n(?:Tetszik|Hozzászólás|Megosztás|Küldés|Like|Comment|Share|Send|Válasz|Reply|Összes reakció|All reactions)\b[\s\S]*$/;
  var articles = Array.prototype.slice.call(document.querySelectorAll('[role="article"]')).filter(function (a) {
    return !(a.parentElement && a.parentElement.closest('[role="article"]')); // skip comments
  });
  var posts = [], seen = {};
  articles.forEach(function (article) {
    var link = Array.prototype.map.call(article.querySelectorAll("a[href]"), function (a) { return a.href; })
      .filter(function (h) { return /\/groups\/[^/]+\/(?:posts|permalink)\/\d+/.test(h); })[0] || "";
    var url = link.replace(/^https:\/\/(?:m|web|www)\.facebook\.com(\/groups\/[^/]+\/(?:posts|permalink)\/\d+).*$/, "https://www.facebook.com$1");
    var message = article.querySelector('[data-ad-preview="message"],[data-ad-comet-preview="message"]');
    var text = ((message || article).innerText || "").replace(noise, "")
      .replace(/(?:\s+(?:Tetszik|Hozzászólás|Megosztás|Küldés|Like|Comment|Share|Send))+\s*$/, "").trim().slice(0, 5000);
    if (text.length < 30) return;
    if (!/^https:\/\/www\.facebook\.com\/groups\//.test(url)) {
      var hash = 0;
      for (var i = 0; i < Math.min(text.length, 600); i++) hash = (hash * 31 + text.charCodeAt(i)) | 0;
      url = group.url + "/?erdo_post=" + (hash >>> 0).toString(36);
    }
    if (seen[url]) return;
    seen[url] = true;
    posts.push({ url: url, text: text });
  });
  var json = JSON.stringify({ type: "erdo-otthon-facebook", version: 1, group: group, posts: posts });
  var box = document.createElement("div");
  box.setAttribute("style", "position:fixed;z-index:2147483647;top:16px;right:16px;width:min(420px,90vw);background:#0d2824;color:#fff;padding:14px;border-radius:12px;font:13px/1.4 system-ui,sans-serif;box-shadow:0 8px 30px #0007");
  var info = document.createElement("div");
  info.textContent = "ErdőOtthon: " + posts.length + " bejegyzés összegyűjtve a betöltött oldalról. Másold ki, és illeszd be az ErdőOtthon Források fülén a „Zárt Facebook-csoportok” mezőbe. Több bejegyzéshez görgess tovább, és kattints újra.";
  var area = document.createElement("textarea");
  area.value = json;
  area.readOnly = true;
  area.setAttribute("style", "width:100%;height:90px;margin:8px 0;font:11px monospace;color:#000");
  var close = document.createElement("button");
  close.textContent = "Bezárás";
  close.onclick = function () { box.remove(); };
  box.appendChild(info); box.appendChild(area); box.appendChild(close);
  document.body.appendChild(box);
  area.select();
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(json).then(function () {
      info.textContent += " (A vágólapra másolva.)";
    }, function () {});
  }
})();
