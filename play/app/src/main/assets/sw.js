// En la app de Play Store el juego ya viene adentro: borra la copia que guardaba la app anterior.
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', e => e.waitUntil(caches.keys().then(k => Promise.all(k.map(c => caches.delete(c))))));
