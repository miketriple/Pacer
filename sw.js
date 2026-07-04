/* ============================================================
   PACER — sw.js
   The PWA is retired (2026-07-03): the Android APK is the real app and the
   web build is a plain site. This self-destructing worker exists only so
   browsers that installed an earlier version recover: it replaces the old
   worker (the file is byte-different, so browsers pick it up on the next
   visit), wipes every cache, unregisters itself, and reloads its clients so
   they leave service-worker control and fetch fresh from the network.
   Keep this file deployed for a while; it is inert for new visitors.
   ============================================================ */

self.addEventListener('install', () => {
  self.skipWaiting();
});

self.addEventListener('activate', event => {
  event.waitUntil((async () => {
    for (const key of await caches.keys()) await caches.delete(key);
    await self.registration.unregister();
    const clients = await self.clients.matchAll({ type: 'window' });
    clients.forEach(client => client.navigate(client.url));
  })());
});
