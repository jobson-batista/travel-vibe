// Service worker: keeps the app available offline, plus the photos already seen.
// Data (places and queue) lives in IndexedDB, managed by the app.
// The Angular build gives files hashed names, so the install step reads index.html to find them.
const VERSION = 'v17';
const APP_CACHE = `app-${VERSION}`;
const PHOTO_CACHE = 'photos-v1';
const STATIC_FILES = [
  '/',
  '/index.html',
  '/manifest.webmanifest',
  '/favicon.ico',
  '/icons/favicon.svg',
  '/icons/icon-192.png',
  '/logo/wordmark-white.svg',
  '/logo/wordmark-black.svg',
  '/leaflet/marker-icon.png',
  '/leaflet/marker-icon-2x.png',
  '/leaflet/marker-shadow.png',
  '/leaflet/layers.png',
  '/leaflet/layers-2x.png',
];

/** Scripts and stylesheets referenced by index.html (main, polyfills, styles and the lazy chunks they preload). */
async function buildFiles() {
  const html = await (await fetch('/index.html', { cache: 'reload' })).text();
  const refs = [...html.matchAll(/(?:src|href)="([^"]+\.(?:js|css))"/g)].map((m) => new URL(m[1], self.location.origin).pathname);
  return [...new Set(refs)];
}

self.addEventListener('install', (ev) => {
  ev.waitUntil((async () => {
    const cache = await caches.open(APP_CACHE);
    const files = [...STATIC_FILES, ...(await buildFiles())];
    await cache.addAll(files.map((u) => new Request(u, { cache: 'reload' })));
    await self.skipWaiting();
  })());
});

self.addEventListener('activate', (ev) => {
  // Drops old app caches and the photo cache from before the English rename ("fotos-*").
  const stale = (n) => (n.startsWith('app-') && n !== APP_CACHE) || n.startsWith('fotos-');
  ev.waitUntil(caches.keys()
    .then((names) => Promise.all(names.filter(stale).map((n) => caches.delete(n))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', (ev) => {
  const req = ev.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;

  // Photos and profile photos (new id on every change): from the cache if already seen; otherwise from the network (and cache it).
  if (url.pathname.startsWith('/api/photos/') || url.pathname.startsWith('/api/avatars/')) {
    ev.respondWith(caches.open(PHOTO_CACHE).then(async (cache) => {
      const cached = await cache.match(req);
      if (cached) return cached;
      const response = await fetch(req);
      if (response.ok) cache.put(req, response.clone());
      return response;
    }));
    return;
  }
  // Other API calls and the health check: always from the network.
  if (url.pathname.startsWith('/api/') || url.pathname.startsWith('/actuator/')) return;

  // App files: hashed build files never change, so the cache wins; index.html is refreshed in the background.
  const key = req.mode === 'navigate' ? '/index.html' : url.pathname;
  ev.respondWith(caches.open(APP_CACHE).then(async (cache) => {
    const cached = await cache.match(key);
    const fromNetwork = fetch(req).then((r) => {
      if (r.ok && r.type === 'basic') cache.put(key, r.clone());
      return r;
    }).catch(() => cached);
    return cached || fromNetwork;
  }));
});

// Notifications (Web Push). The server sends { title, body, url, tag }; url is a route inside the app.
const ROUTE = /^\/[A-Za-z0-9/_-]{0,200}$/;

self.addEventListener('push', (ev) => {
  let data = {};
  try {
    data = ev.data ? ev.data.json() : {};
  } catch { /* not JSON: show the generic notification */ }
  const text = (v, max) => (typeof v === 'string' ? v.slice(0, max) : '');
  const url = ROUTE.test(data.url) ? data.url : '/';
  // iPhone and Chrome require every push to show a notification.
  ev.waitUntil(self.registration.showNotification(text(data.title, 120) || 'Travel Vibe', {
    body: text(data.body, 300),
    icon: '/icons/icon-192.png',
    tag: text(data.tag, 100) || undefined,
    data: { url },
  }));
});

self.addEventListener('notificationclick', (ev) => {
  ev.notification.close();
  const url = ROUTE.test(ev.notification.data?.url) ? ev.notification.data.url : '/';
  ev.waitUntil((async () => {
    const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    const open = windows.find((c) => new URL(c.url).origin === self.location.origin);
    if (open) {
      await open.focus();
      open.postMessage({ type: 'open', url });
      return;
    }
    await self.clients.openWindow(`/#${url}`);
  })());
});
