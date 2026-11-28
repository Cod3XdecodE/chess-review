// Cache hors ligne. Change VERSION à chaque mise à jour importante.
const VERSION = "cr-1";
const CORE = ["./", "index.html", "app.js", "core.js", "engine.js", "lib/chess.js", "pieces.css",
  "engine/stockfish.js", "engine/stockfish.wasm", "openings.tsv", "icon.svg", "manifest.webmanifest"];

self.addEventListener("install", e => {
  e.waitUntil(caches.open(VERSION).then(c => c.addAll(CORE)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== VERSION).map(k => caches.delete(k)))).then(() => self.clients.claim()));
});
self.addEventListener("fetch", e => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin) return;
  const heavy = /\.(wasm|tsv)$/.test(url.pathname);
  if (heavy) {
    // Gros fichiers : cache d'abord.
    e.respondWith(caches.match(e.request).then(r => r || fetch(e.request).then(res => {
      const copy = res.clone(); caches.open(VERSION).then(c => c.put(e.request, copy)); return res;
    })));
  } else {
    // Le reste : réseau d'abord (pour avoir les mises à jour), cache si hors ligne.
    e.respondWith(fetch(e.request).then(res => {
      if (res.ok) { const copy = res.clone(); caches.open(VERSION).then(c => c.put(e.request, copy)); }
      return res;
    }).catch(() => caches.match(e.request, { ignoreSearch: true }).then(r => r || caches.match("./"))));
  }
});
