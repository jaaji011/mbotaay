self.addEventListener('push', (event) => {
  let payload = {}
  try { payload = event.data ? event.data.json() : {} } catch { payload = {} }
  const title = payload.title || 'Mbotaay'
  const options = {
    body: payload.body || 'Vous avez une nouvelle information.',
    icon: '/mbotaay-logo.png',
    badge: '/mbotaay-logo.png',
    tag: payload.tag || 'mbotaay-update',
    data: { url: payload.url || '/mon-espace' },
    renotify: false,
  }
  event.waitUntil(self.registration.showNotification(title, options))
})

self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const target = new URL(event.notification.data?.url || '/mon-espace', self.location.origin).href
  event.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clients) => {
    const existing = clients.find((client) => client.url.startsWith(self.location.origin))
    if (existing) return existing.navigate(target).then(() => existing.focus())
    return self.clients.openWindow(target)
  }))
})
