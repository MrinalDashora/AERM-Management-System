/* AERM Web Push Service Worker (iOS 16.4+ Standalone PWA & Desktop/Android Browsers) */
self.addEventListener('install', () => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim());
});

self.addEventListener('push', (event) => {
  let payload = {};
  try {
    payload = event.data ? event.data.json() : {};
  } catch {
    payload = { notification: { title: 'AERM Alert', body: event.data ? event.data.text() : '' } };
  }

  const data = payload.data || {};
  const notif = payload.notification || {};
  const title = data.title || notif.title || 'AERM Update';
  const body = data.body || notif.body || 'You have a new workspace update.';
  const type = data.type || 'system';
  const referenceId = data.referenceId || '';
  const tag = data.notificationId || referenceId || 'aerm-alert';
  const deepUrl = `/?notifType=${encodeURIComponent(type)}&ref=${encodeURIComponent(referenceId)}`;

  event.waitUntil(
    self.registration.showNotification(title, {
      body,
      icon: '/icon-192.png',
      badge: '/icon-192.png',
      tag,
      renotify: true,
      requireInteraction: type === 'notice',
      vibrate: [200, 100, 200],
      data: {
        url: deepUrl,
        type,
        referenceId,
      },
    })
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const payloadData = (event.notification && event.notification.data) || {};
  const notifType = payloadData.type || 'system';
  const referenceId = payloadData.referenceId || '';
  const targetUrl =
    payloadData.url ||
    `/?notifType=${encodeURIComponent(notifType)}&ref=${encodeURIComponent(referenceId)}`;

  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clients) => {
      for (const client of clients) {
        if ('focus' in client) {
          try {
            client.postMessage({
              type: 'AERM_NAVIGATE',
              notifType,
              referenceId,
            });
          } catch {
            // Ignore postMessage errors
          }
          return client.focus();
        }
      }
      if (self.clients.openWindow) {
        return self.clients.openWindow(targetUrl);
      }
      return undefined;
    })
  );
});
