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
  const tag = data.notificationId || data.referenceId || 'aerm-alert';

  event.waitUntil(
    self.registration.showNotification(title, {
      body,
      icon: '/icon-192.png',
      badge: '/icon-192.png',
      tag,
      renotify: true,
      data: {
        url: '/',
        type: data.type || 'system',
        referenceId: data.referenceId || '',
      },
    })
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const targetUrl = (event.notification.data && event.notification.data.url) || '/';
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clients) => {
      for (const client of clients) {
        if ('focus' in client) {
          client.focus();
          return;
        }
      }
      if (self.clients.openWindow) {
        return self.clients.openWindow(targetUrl);
      }
    })
  );
});
