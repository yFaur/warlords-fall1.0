// Guarda el juego en el equipo. v1.0.45: abre al instante con la versión guardada (también sin internet) y, mientras tanto, busca si hay una nueva.
// La nueva se baja entera y se revisa antes de reemplazar a la guardada; la página avisa sobre el botón JUGAR. Acá no se toca nada del progreso del jugador.
const C = 'wf-v1', V = './version.txt', ICO = ['./manifest.webmanifest', './icon-192.png', './icon-512.png'];
const leer = async r => {   // solo sirve una página completa del juego
  if (!r || !r.ok) return null; const t = await r.text(), m = /id="titleVer">v([\d.]+)</.exec(t.slice(0, 400000)); return m && /<\/html>\s*$/.test(t) ? { t, v: m[1] } : null;
};
const guardar = async p => {
  const c = await caches.open(C); await c.put('./', new Response(p.t, { headers: { 'Content-Type': 'text/html; charset=utf-8' } })); await c.put(V, new Response(p.v)); await c.delete('./index.html');
};
const avisar = async m => { (await self.clients.matchAll({ type: 'window', includeUncontrolled: true })).forEach(w => w.postMessage(m)); };
let yendo = null;
const buscar = () => yendo || (yendo = (async () => {
  const r = await fetch(V + '?t=' + Date.now(), { cache: 'no-store' }); if (!r.ok) return; const nv = (await r.text()).trim(); if (!/^\d+(\.\d+)+$/.test(nv)) return;
  const c = await caches.open(C), q = await c.match(V), hv = q && await c.match('./') ? (await q.text()).trim() : '';
  if (hv !== nv) {
    if (hv) avisar({ wf: 'baja', v: nv });
    let p = await leer(await fetch('./', { cache: 'no-cache' })); if (!p || p.v !== nv) p = await leer(await fetch('./?v=' + nv, { cache: 'no-store' })) || p;
    if (!p) { avisar({ wf: 'nada' }); return; } await guardar(p); avisar({ wf: 'lista', v: p.v });
  } else avisar({ wf: 'lista', v: hv });
})().catch(() => avisar({ wf: 'nada' })).catch(() => {}).then(() => { yendo = null; }));
self.addEventListener('install', e => { e.waitUntil(caches.open(C).then(c => c.addAll(ICO)).catch(() => {})); self.skipWaiting(); });
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));
self.addEventListener('message', e => { if (e.data === 'buscar') e.waitUntil(buscar()); });
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url); if (e.request.method !== 'GET' || u.origin !== location.origin || u.pathname.endsWith('/version.txt')) return;
  if (e.request.mode === 'navigate') {
    const P = (async () => {
      const c = await caches.open(C), g = await c.match('./'); if (g) return { r: g, fin: buscar() };
      try { const r = await fetch(e.request); return { r, fin: leer(r.clone()).then(p => p && guardar(p)) }; } catch (x) { return { r: await c.match('./index.html') || Response.error() }; }
    })();
    e.respondWith(P.then(x => x.r)); e.waitUntil(P.then(x => x.fin).catch(() => {})); return;
  }
  e.respondWith(fetch(e.request, { cache: 'no-cache' }).then(r => { if (r.ok) { const cp = r.clone(); caches.open(C).then(c => c.put(e.request, cp)); } return r; }).catch(() => caches.match(e.request, { ignoreSearch: true }).then(r => r || Response.error())));
});
