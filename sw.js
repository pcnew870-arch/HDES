// ============================================
// Service Worker - حديث (my-app)
// ============================================

const CACHE_NAME = 'hadeeth-app-v7';
const ASSET_CACHE_NAME = 'hadeeth-assets-v2';

const PRECACHE_ASSETS = [
  './index.html',
  './register.html',
  './profile.html',
  './settings.html',
  './stages.html',
  './m_c.css',
  './stting_mc.js',
  './reminders.js',
  './manifest.json',
  './حديث.png',
  './icon-192.png',
  './icon-512.png',
  './icon-512-maskable.png',
];

const STAGE_PAGES = [];
for (let group = 1; group <= 17; group++) {
  STAGE_PAGES.push(`./g${group}_level1.html`);
  STAGE_PAGES.push(`./g${group}_t1.html`);
  STAGE_PAGES.push(`./g${group}_t2.html`);
  STAGE_PAGES.push(`./g${group}_t3.html`);
}

const SUPPORT_ASSETS = [
  './losson_code/losson.css',
  './losson_code/losson.js',
  './test_code/style_test.css',
  './test_code/script_test.js',
  './test_code/t_2.css',
  './test_code/t_2.js',
  './test_code/t_3.css',
  './test_code/t_3.js',
  './sound/buttem.mp3',
  './sound/boom.mp3',
];

// ============================================
// ✅ دالة مساعدة: أضف الملف فقط إذا لم يكن موجوداً
// ============================================
async function addIfMissing(cache, url) {
  const existing = await cache.match(url);
  if (existing) {
    return { url, status: 'skipped' };
  }
  try {
    await cache.add(url);
    return { url, status: 'downloaded' };
  } catch (err) {
    return { url, status: 'failed', error: err };
  }
}

// ============================================
// 📣 إرسال التقدم للصفحات
// ============================================
function broadcastProgress(payload) {
  self.clients.matchAll({ includeUncontrolled: true }).then(clients => {
    clients.forEach(client => {
      client.postMessage({ type: 'PRECACHE_PROGRESS', ...payload });
    });
  });
}

function broadcastDone(payload) {
  self.clients.matchAll({ includeUncontrolled: true }).then(clients => {
    clients.forEach(client => {
      client.postMessage({ type: 'PRECACHE_DONE', ...payload });
    });
  });
}

async function scanAndCacheStageAssets() {
  const cache = await caches.open(ASSET_CACHE_NAME);
  const queue = [
    ...PRECACHE_ASSETS,
    ...SUPPORT_ASSETS,
    ...STAGE_PAGES,
  ];
  const discovered = new Set(queue);

  for (const pageUrl of STAGE_PAGES) {
    try {
      const response = await fetch(pageUrl, { cache: 'no-store' });
      if (!response.ok) continue;
      const html = await response.text();
      const references = html.match(/(?:src|href|image|audio)\s*[:=]\s*["']([^"'<>]+)["']/gi) || [];
      references.forEach(match => {
        const valueMatch = match.match(/["']([^"'<>]+)["']/);
        if (!valueMatch) return;
        let url = valueMatch[1].trim();
        if (!url || /^(?:https?:|data:|#)/i.test(url)) return;
        if (!url.startsWith('./') && !url.startsWith('/')) url = './' + url;
        discovered.add(new URL(url, self.registration.scope).pathname.startsWith('/')
          ? new URL(url, self.registration.scope).href
          : url);
      });
    } catch (error) {
      console.warn('تعذر فحص مرحلة للتخزين:', pageUrl, error);
    }
  }

  const assetList = Array.from(discovered);
  let processed = 0;
  let downloaded = 0;
  let skipped = 0;
  let failed = 0;
  const total = assetList.length;

  for (const url of assetList) {
    const result = await addIfMissing(cache, url);
    processed++;
    if (result.status === 'downloaded') downloaded++;
    else if (result.status === 'skipped') skipped++;
    else failed++;
    if (processed % 5 === 0 || processed === total) {
      broadcastProgress({ processed, downloaded, skipped, failed, total });
    }
  }

  broadcastDone({ downloaded, skipped, failed, total });
  return { downloaded, skipped, failed, total };
}

// ============================================
// 1) التثبيت: حمّل فقط الملفات الناقصة
// ============================================
self.addEventListener('install', event => {
  event.waitUntil(
    caches.open(CACHE_NAME)
      .then(async cache => {
        console.log('📦 بدء التحقق من الملفات...');

        const total = PRECACHE_ASSETS.length;
        let processed = 0;
        let downloaded = 0;
        let skipped = 0;
        let failed = 0;

        await Promise.allSettled(
          PRECACHE_ASSETS.map(async url => {
            const result = await addIfMissing(cache, url);

            processed++;
            if (result.status === 'downloaded') downloaded++;
            else if (result.status === 'skipped') skipped++;
            else failed++;

            broadcastProgress({ processed, downloaded, skipped, failed, total });

            if (result.status === 'downloaded') {
              console.log(`⬇️ (${processed}/${total}) تنزيل:`, url);
            } else if (result.status === 'skipped') {
              console.log(`⏭️ (${processed}/${total}) موجود:`, url);
            } else {
              console.warn(`⚠️ (${processed}/${total}) فشل:`, url, result.error);
            }

            return result;
          })
        );

        console.log(`🎉 انتهى: جديد=${downloaded} | موجود=${skipped} | فشل=${failed}`);
        broadcastDone({ downloaded, skipped, failed, total });
        await scanAndCacheStageAssets();
        return self.skipWaiting();
      })
  );
});

// ============================================
// 2) التفعيل: احذف الكاش القديم
// ============================================
self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys()
      .then(keys => {
        return Promise.all(
          keys
            .filter(key => key !== CACHE_NAME && key !== ASSET_CACHE_NAME)
            .map(key => {
              console.log('🗑️ حذف كاش قديم:', key);
              return caches.delete(key);
            })
        );
      })
      .then(() => self.clients.claim())
  );
});

self.addEventListener('online', () => {
  scanAndCacheStageAssets().catch(error => {
    console.warn('تعذر استكمال التنزيل عند الاتصال:', error);
  });
});

self.addEventListener('notificationclick', event => {
  event.notification.close();
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(clients => {
      const appClient = clients.find(client => client.url.startsWith(self.registration.scope));
      if (appClient) return appClient.focus();
      return self.clients.openWindow(self.registration.scope);
    })
  );
});

// ============================================
// 3) الجلب: الشبكة أولاً مع نسخة محفوظة للاستخدام دون اتصال
// ============================================
self.addEventListener('fetch', event => {
  if (event.request.method !== 'GET') return;

  if (event.request.headers.get('accept')?.includes('text/html')) {
    event.respondWith(
      fetch(event.request)
        .then(response => {
          const copy = response.clone();
          caches.open(CACHE_NAME).then(cache => cache.put(event.request, copy));
          return response;
        })
        .catch(async () => {
          const cached = await caches.match(event.request);
          if (cached) return cached;
          const home = await caches.match('./index.html');
          return home || Response.error();
        })
    );
    return;
  }

  event.respondWith(
    fetch(event.request, { cache: 'no-store' })
      .then(response => {
        if (response.ok) {
          caches.open(ASSET_CACHE_NAME).then(cache => cache.put(event.request, response.clone()));
        }
        return response;
      })
      .catch(async () => {
        const cache = await caches.open(ASSET_CACHE_NAME);
        const cached = await cache.match(event.request);
        return cached || Response.error();
      })
  );
});

// ============================================
// 4) رسائل من الصفحة
// ============================================
self.addEventListener('message', event => {
  const data = event.data;

  // 🗑️ حذف الكاش
  if (data === 'CLEAR_CACHE') {
    event.waitUntil(
      caches.keys()
        .then(keys => Promise.all(keys.map(k => caches.delete(k))))
        .then(() => {
          console.log('✅ تم حذف كل الكاش');
          return self.registration.unregister();
        })
        .then(() => self.clients.matchAll())
        .then(clients => clients.forEach(c => c.navigate(c.url)))
    );
  }

  if (data && data.type === 'START_FULL_PRECACHE') {
    event.waitUntil(
      scanAndCacheStageAssets().catch(error => {
        console.warn('تعذر بدء التنزيل الكامل:', error);
      })
    );
  }

  // 💚 KEEP_ALIVE
  if (data && data.type === 'KEEP_ALIVE') {
    console.log('💚 KEEP_ALIVE');
    if (self.registration && !self.registration.active) return;
    event.waitUntil(
      scanAndCacheStageAssets().catch(error => {
        console.warn('تعذر استكمال التنزيل أثناء استمرار التطبيق:', error);
      })
    );
  }

  // 🕐 صفحة الانتظار جاهزة
  if (data && data.type === 'PAGE_READY') {
    event.waitUntil(scanAndCacheStageAssets());
    caches.open(CACHE_NAME).then(async cache => {
      let found = 0;
      for (const url of PRECACHE_ASSETS) {
        const match = await cache.match(url);
        if (match) found++;
      }

      if (found >= PRECACHE_ASSETS.length) {
        event.source?.postMessage({ type: 'PRECACHE_DONE' });
      } else {
        event.source?.postMessage({
          type: 'PRECACHE_PROGRESS',
          processed: found,
          total: PRECACHE_ASSETS.length,
          downloaded: 0,
          skipped: found,
          failed: 0,
        });
      }
    });
  }
});