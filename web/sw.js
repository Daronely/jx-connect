const version = '0.21.1';
const cacheName = 'jx-shell-' + version;
const files = ['./bridge.js?v=0.21.1','./start-dark.png?v=0.21.1','./start-light.png?v=0.21.1','./boot.js?v=0.21.1','./language.js?v=0.21.1','./phone.js?v=0.21.1','./','./style.css?v=0.21.1','./icon.png?v=0.21.1','./app.js?v=0.21.1','./pairing.js?v=0.21.1','./update.js?v=0.21.1','./app.webmanifest','./jsQR.js','./gallery.js?v=0.21.1','./day.webp','./night.webp','./device.svg?v=0.21.1','./device-sky.svg?v=0.21.1','./vazirmatn.woff2'];
const urls = new Set(files.map(path => new URL(path,self.registration.scope).href));
async function populate() {
  const cache = await caches.open(cacheName);
  await cache.addAll(Array.from(urls,url => new Request(url,{cache:'reload',redirect:'error'})));
}
self.addEventListener('install', event => event.waitUntil(populate().then(()=>self.skipWaiting())));
self.addEventListener('activate', event => event.waitUntil((async () => {
  for (const key of await caches.keys()) {
    if (key.startsWith('jx-shell-') && key !== cacheName) await caches.delete(key);
  }
  await self.clients.claim();
  for(const client of await self.clients.matchAll({type:'window'})) client.postMessage({type:'jx-ready'});
})()));
self.addEventListener('message',event=>{
  if (!event.ports.length) return;
  event.waitUntil((async()=>{
    try {
      if (event.data === 'repair') await populate();
      event.ports[0].postMessage(version);
    } catch { event.ports[0].postMessage(null); }
  })());
});
self.addEventListener('fetch', event => {
  if (event.request.method !== 'GET' || !urls.has(event.request.url)) return;
  event.respondWith(caches.open(cacheName).then(async cache => (await cache.match(event.request)) || fetch(event.request)));
});
