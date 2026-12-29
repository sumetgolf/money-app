// เปลี่ยนเลขเวอร์ชันทุกครั้งที่แก้ไฟล์ แล้วแอพจะอัปเดตเอง
const VER = 'v1';
const SHELL = ['./', 'index.html', 'style.css', 'app.js', 'slip.js', 'manifest.json', 'icon-192.png',
  'vendor/tesseract.min.js', 'vendor/jsQR.js',
  'vendor/ibm-plex-sans-thai-thai-400-normal.woff2', 'vendor/ibm-plex-sans-thai-thai-600-normal.woff2',
  'vendor/ibm-plex-sans-thai-latin-400-normal.woff2', 'vendor/ibm-plex-sans-thai-latin-600-normal.woff2'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(VER).then(c => c.addAll(SHELL)).then(() => self.skipWaiting()));
});
self.addEventListener('activate', e => {
  e.waitUntil(caches.keys()
    .then(ks => Promise.all(ks.filter(k => ![VER, 'vendor', 'shared'].includes(k)).map(k => caches.delete(k))))
    .then(() => self.clients.claim()));
});

// รับรูปที่กดแชร์มาจากแกลเลอรี/แอพธนาคาร
async function receiveShare(req) {
  const form = await req.formData();
  const c = await caches.open('shared');
  let i = 0;
  for (const f of form.getAll('slips')) {
    await c.put(`./shared/${Date.now()}-${i++}`, new Response(f, { headers: { 'content-type': f.type || 'image/jpeg' } }));
  }
  return Response.redirect('./?shared=1', 303);
}

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (url.origin !== location.origin) return;
  if (e.request.method === 'POST' && url.pathname.endsWith('/share')) return e.respondWith(receiveShare(e.request));
  if (e.request.method !== 'GET') return;
  if (url.pathname.includes('/vendor/')) {           // ไฟล์ใหญ่ ไม่เปลี่ยน: ใช้จากเครื่องก่อน
    e.respondWith(caches.match(e.request).then(hit => hit || fetch(e.request).then(r => {
      if (r.ok) { const copy = r.clone(); e.waitUntil(caches.open('vendor').then(c => c.put(e.request, copy))); }
      return r;
    })));
    return;
  }
  e.respondWith(fetch(e.request).then(r => {         // ไฟล์แอพ: เอาตัวใหม่ก่อน ไม่มีเน็ตใช้ตัวในเครื่อง
    if (r.ok) { const copy = r.clone(); e.waitUntil(caches.open(VER).then(c => c.put(e.request, copy))); }
    return r;
  }).catch(() => caches.match(e.request, { ignoreSearch: true }).then(r => r || caches.match('index.html'))));
});
