/* JaText service worker.
   Strategy: network-first for navigations and JS/CSS so every Cloudflare
   Pages deployment is picked up immediately when online. The cache only
   serves as an offline fallback, never as a stale copy. */
const CACHE_NAME = "jatext-runtime-v1";

self.addEventListener("install", (event) => {
  event.waitUntil(
    (async () => {
      // Precache the shell so the app works offline even if the user goes
      // offline right after installing.
      const cache = await caches.open(CACHE_NAME);
      try {
        await cache.addAll(["/", "/manifest.json", "/icon-192.png", "/icon-512.png"]);
      } catch (err) {
        // Non-fatal: network-first will fill the cache during normal use.
      }
      await self.skipWaiting();
    })()
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    (async () => {
      const keys = await caches.keys();
      await Promise.all(
        keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k))
      );
      await self.clients.claim();
    })()
  );
});

async function networkFirst(request, { fallbackToRoot = false } = {}) {
  const cache = await caches.open(CACHE_NAME);
  try {
    const fresh = await fetch(request);
    if (fresh && fresh.ok && fresh.status === 200) {
      cache.put(request, fresh.clone());
    }
    return fresh;
  } catch (err) {
    const cached = await cache.match(request, { ignoreSearch: true });
    if (cached) return cached;
    if (fallbackToRoot) {
      const root = await cache.match("/");
      if (root) return root;
    }
    throw err;
  }
}

self.addEventListener("fetch", (event) => {
  const { request } = event;
  if (request.method !== "GET") return;

  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;
  // Digital Asset Links must always be served raw from the network.
  if (url.pathname.startsWith("/.well-known/")) return;
  if (url.pathname === "/sw.js") return;

  const accept = request.headers.get("accept") || "";
  const isNavigation =
    request.mode === "navigate" || accept.includes("text/html");
  const isCode =
    request.destination === "script" ||
    request.destination === "style" ||
    url.pathname.startsWith("/_next/static");

  if (isNavigation) {
    event.respondWith(networkFirst(request, { fallbackToRoot: true }));
    return;
  }
  if (isCode) {
    event.respondWith(networkFirst(request));
    return;
  }
  // Everything else (icons, images): network first, cache fallback offline.
  event.respondWith(networkFirst(request).catch(() => Response.error()));
});
