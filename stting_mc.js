/* ============================================================
   ⚙️ settings-loader.js
   ملف مشترك: يطبّق الإعدادات (الوضع + حجم الخط) فوراً على كل الصفحات
   ضعه في <head> قبل أي CSS أو سكربت آخر
   ============================================================ */
(function() {
  const installBannerKey = 'hadeeth_pwa_install_banner_closed';
  const installLaterKey = 'hadeeth_pwa_install_later';
  let deferredInstallPrompt = null;
  let appInstalled = false;

  function ensurePwaTags() {
    if (!window.AndroidNotifications) {
      if (!document.querySelector('link[rel="manifest"]')) {
        const manifestLink = document.createElement('link');
        manifestLink.rel = 'manifest';
        manifestLink.href = 'manifest.json';
        document.head.appendChild(manifestLink);
      }
      if (!document.querySelector('meta[name="apple-mobile-web-app-capable"]')) {
        const appleMeta = document.createElement('meta');
        appleMeta.name = 'apple-mobile-web-app-capable';
        appleMeta.content = 'yes';
        document.head.appendChild(appleMeta);
      }
      if (!document.querySelector('link[rel="apple-touch-icon"]')) {
        const appleIcon = document.createElement('link');
        appleIcon.rel = 'apple-touch-icon';
        appleIcon.href = 'icon-192.png';
        document.head.appendChild(appleIcon);
      }
    }
  }

  ensurePwaTags();

  function displayAppDownloadBanner() {
    if (window.AndroidNotifications) return;
    if (appInstalled) return;
    if (window.matchMedia('(display-mode: standalone)').matches) return;
    const pagePath = window.location.pathname;
    if (pagePath !== '/'
        && !pagePath.endsWith('/index.html')
        && pagePath !== '/HDES'
        && pagePath !== '/HDES/') return;
    if (document.getElementById('hadeethAppDownloadBanner')) return;
    try {
      if (localStorage.getItem(installBannerKey) === '1') return;
      if (sessionStorage.getItem(installLaterKey) === '1') return;
    } catch (error) {
      console.warn('تعذر قراءة حالة رسالة تنزيل التطبيق:', error);
    }

    const style = document.createElement('style');
    style.id = 'hadeethAppDownloadBannerStyle';
    style.textContent = `
      .hadeeth-app-download-banner {
        position: fixed;
        inset-inline: 12px;
        top: calc(12px + env(safe-area-inset-top, 0px));
        z-index: 12000;
        max-width: 520px;
        margin-inline: auto;
        min-height: 58px;
        padding: 10px 122px 10px 12px;
        direction: rtl;
        border: 1px solid rgba(46,125,50,.35);
        border-radius: 14px;
        background: #ffffff;
        color: #1b3a1f;
        box-shadow: 0 10px 34px rgba(0,0,0,.22);
        font-family: 'Segoe UI', Tahoma, sans-serif;
        line-height: 1.45;
        display: flex;
        align-items: center;
      }
      html[data-theme="dark"] .hadeeth-app-download-banner {
        background: #242724;
        color: #edf4ef;
        border-color: #4c6952;
      }
      .hadeeth-app-download-banner strong { display: block; margin-bottom: 3px; }
      .hadeeth-app-download-banner a {
        color: #1976d2;
        font-weight: 700;
      }
      .hadeeth-app-download-menu,
      .hadeeth-app-download-close {
        position: absolute;
        border: 0;
        background: transparent;
        color: inherit;
        cursor: pointer;
        width: 34px;
        height: 34px;
      }
      .hadeeth-app-download-menu {
        inset-inline-end: 8px;
        top: 12px;
        font-size: 20px;
        line-height: 34px;
        padding: 0;
      }
      .hadeeth-app-download-close {
        display: none;
      }
      .hadeeth-app-download-options {
        position: absolute;
        inset-inline-end: 8px;
        top: 48px;
        min-width: 150px;
        padding: 6px;
        border: 1px solid rgba(46,125,50,.25);
        border-radius: 10px;
        background: #fff;
        box-shadow: 0 8px 24px rgba(0,0,0,.18);
      }
      html[data-theme="dark"] .hadeeth-app-download-options {
        background: #242724;
        border-color: #4c6952;
      }
      .hadeeth-app-download-options button {
        width: 100%;
        border: 0;
        border-radius: 7px;
        background: transparent;
        color: inherit;
        cursor: pointer;
        padding: 9px 10px;
        text-align: right;
        font-family: inherit;
      }
      .hadeeth-app-download-options button:hover {
        background: rgba(46,125,50,.10);
      }
      .hadeeth-app-download-link {
        position: absolute;
        inset-inline-end: 46px;
        top: 11px;
        border: 0;
        min-height: 36px;
        display: inline-flex;
        align-items: center;
        justify-content: center;
        padding: 7px 12px;
        border-radius: 10px;
        background: #1976d2;
        color: #fff !important;
        text-decoration: none;
        box-sizing: border-box;
      }
      @media (max-width: 480px) {
        .hadeeth-app-download-banner {
          padding: 9px 112px 9px 8px;
          min-height: 56px;
        }
        .hadeeth-app-download-link {
          inset-inline-end: 42px;
          top: 10px;
          width: auto;
          padding-inline: 10px;
        }
      }
    `;
    document.head.appendChild(style);

    const banner = document.createElement('aside');
    banner.id = 'hadeethAppDownloadBanner';
    banner.className = 'hadeeth-app-download-banner';
    banner.setAttribute('role', 'complementary');
    banner.setAttribute('aria-label', 'تنزيل تطبيق حديث');

    const message = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = 'هل تريد إضافة الموقع إلى جهازك؟';
    const text = document.createElement('span');
    text.textContent = 'أضف حديث إلى جهازك للوصول السريع.';
    message.append(title, text);

    const installButton = document.createElement('button');
    installButton.type = 'button';
    installButton.className = 'hadeeth-app-download-link';
    installButton.textContent = 'إضافة';

    installButton.addEventListener('click', async () => {
      installButton.disabled = true;
      // installButton.textContent = 'جارٍ التثبيت…';

      try {
        if (typeof navigator.install === 'function') {
          await navigator.install();
          deferredInstallPrompt = null;
        } else if (deferredInstallPrompt) {
          await deferredInstallPrompt.prompt();
          const choice = await deferredInstallPrompt.userChoice;
          deferredInstallPrompt = null;

          if (choice.outcome !== 'accepted') {
            installButton.disabled = false;
            installButton.textContent = 'إضافة';
            return;
          }
        } else {
          installButton.disabled = false;
          installButton.textContent = 'إضافة';
          return;
        }

        banner.remove();
        try {
          localStorage.setItem(installBannerKey, '1');
        } catch (error) {}
      } catch (error) {
        console.warn('تعذر تثبيت التطبيق مباشرة:', error);
        installButton.disabled = false;
        installButton.textContent = 'إضافة';
      }
    });

    const menuButton = document.createElement('button');
    menuButton.type = 'button';
    menuButton.className = 'hadeeth-app-download-menu';
    menuButton.textContent = '⋮';
    menuButton.setAttribute('aria-label', 'خيارات إضافية');
    menuButton.setAttribute('aria-expanded', 'false');

    const options = document.createElement('div');
    options.className = 'hadeeth-app-download-options';
    options.hidden = true;

    const cancelButton = document.createElement('button');
    cancelButton.type = 'button';
    cancelButton.textContent = 'إلغاء';

    const laterButton = document.createElement('button');
    laterButton.type = 'button';
    laterButton.textContent = 'لاحقًا';

    cancelButton.addEventListener('click', () => {
      try {
        localStorage.setItem(installBannerKey, '1');
      } catch (error) {}
      banner.remove();
    });

    laterButton.addEventListener('click', () => {
      try {
        sessionStorage.setItem(installLaterKey, '1');
      } catch (error) {}
      banner.remove();
    });

    menuButton.addEventListener('click', () => {
      options.hidden = !options.hidden;
      menuButton.setAttribute('aria-expanded', String(!options.hidden));
    });

    options.append(cancelButton, laterButton);
    banner.append(message, installButton, menuButton, options);
    document.body.appendChild(banner);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', displayAppDownloadBanner, { once: true });
  } else {
    displayAppDownloadBanner();
  }

  window.addEventListener('beforeinstallprompt', event => {
    event.preventDefault();
    deferredInstallPrompt = event;
    displayAppDownloadBanner();
  });

  window.addEventListener('appinstalled', () => {
    appInstalled = true;
    deferredInstallPrompt = null;
    const banner = document.getElementById('hadeethAppDownloadBanner');
    if (banner) banner.remove();
  });

  const lastVisitKey = 'app_last_visit_date';
  const visitStreakKey = 'app_visit_streak';
  const now = new Date();
  const today = [
    now.getFullYear(),
    String(now.getMonth() + 1).padStart(2, '0'),
    String(now.getDate()).padStart(2, '0')
  ].join('-');

  try {
    const lastVisit = localStorage.getItem(lastVisitKey);
    if (lastVisit !== today) {
      let streak = 1;
      if (lastVisit) {
        const [year, month, day] = lastVisit.split('-').map(Number);
        const previousDate = new Date(year, month - 1, day);
        const todayDate = new Date(now.getFullYear(), now.getMonth(), now.getDate());
        const dayDifference = Math.round((todayDate - previousDate) / 86400000);
        if (dayDifference === 1) {
          streak = Math.max(1, Number(localStorage.getItem(visitStreakKey)) || 0) + 1;
        }
      }

      localStorage.setItem(lastVisitKey, today);
      localStorage.setItem(visitStreakKey, String(streak));
    }
  } catch (error) {
    console.warn('تعذر تسجيل أيام زيارة التطبيق:', error);
  }

  try {
    const visitDatesKey = 'app_visit_dates';
    const trackingStartedKey = 'app_visit_tracking_started';
    const savedDates = JSON.parse(localStorage.getItem(visitDatesKey) || '[]');
    const visitDates = Array.isArray(savedDates)
      ? savedDates.filter(date => typeof date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(date))
      : [];
    if (!localStorage.getItem(trackingStartedKey)) {
      localStorage.setItem(trackingStartedKey, today);
    }
    if (!visitDates.includes(today)) {
      visitDates.push(today);
    }
    localStorage.setItem(visitDatesKey, JSON.stringify(visitDates.sort().slice(-400)));
  } catch (error) {
    console.warn('تعذر حفظ سجل أيام الزيارة:', error);
  }

  const achievementStorageKey = 'app_notified_achievements';
  const pendingAchievementToastKey = 'app_pending_achievement_toast';
  const achievementDefinitions = [
    { id: 'first-hadith', title: 'حفظ أول حديث', complete: progress => progress.lessons >= 1 },
    { id: 'three-hadiths', title: 'حفظ 3 أحاديث', complete: progress => progress.lessons >= 3 },
    { id: 'five-hadiths', title: 'قارئ مثابر', complete: progress => progress.lessons >= 5 },
    { id: 'all-hadiths', title: 'حفظ جميع الأحاديث', complete: progress => progress.lessons >= 7 },
    { id: 'first-exercise', title: 'حل أول تمرين', complete: progress => progress.exercises >= 1 },
    { id: 'three-exercises', title: 'متمرن نشيط', complete: progress => progress.exercises >= 3 },
    { id: 'five-exercises', title: 'خبير التمارين', complete: progress => progress.exercises >= 5 },
    { id: 'seven-exercises', title: 'سيد التحديات', complete: progress => progress.exercises >= 7 },
    { id: 'ten-stages', title: 'إنجاز 10 مراحل', complete: progress => progress.total >= 10 },
    { id: 'twenty-stages', title: 'إنجاز 20 مرحلة', complete: progress => progress.total >= 20 },
    { id: 'thirty-stages', title: 'إنجاز 30 مرحلة', complete: progress => progress.total >= 30 },
    { id: 'three-day-streak', title: 'الدخول 3 أيام متتالية', complete: progress => progress.visitStreak >= 3 },
    { id: 'seven-day-streak', title: 'الدخول 7 أيام متتالية', complete: progress => progress.visitStreak >= 7 },
    { id: 'fourteen-day-streak', title: 'الدخول أسبوعين متتاليين', complete: progress => progress.visitStreak >= 14 },
    { id: 'thirty-day-streak', title: 'عضو مخلص', complete: progress => progress.visitStreak >= 30 },
    { id: 'ten-visit-days', title: 'عشرة أيام دخول', complete: progress => progress.visitDays >= 10 },
    { id: 'thirty-visit-days', title: 'شهر من التعلم', complete: progress => progress.visitDays >= 30 }
  ];

  function getAchievementProgress() {
    function readList(key) {
      try {
        const value = JSON.parse(localStorage.getItem(key) || '[]');
        return Array.isArray(value) ? value : [];
      } catch (error) {
        console.warn('تعذر قراءة تقدم الإنجازات:', error);
        return [];
      }
    }

    const lessons = readList('solved_lessons_list');
    const exercises = readList('solved_exercises_list');
    let visitDays = 0;
    try {
      const savedVisitDates = JSON.parse(localStorage.getItem('app_visit_dates') || '[]');
      visitDays = Array.isArray(savedVisitDates)
        ? new Set(savedVisitDates.filter(date => /^\d{4}-\d{2}-\d{2}$/.test(date))).size
        : 0;
    } catch (error) {
      console.warn('تعذر قراءة عدد أيام الدخول:', error);
    }
    return {
      lessons: new Set(lessons).size,
      exercises: new Set(exercises).size,
      total: new Set(lessons).size + new Set(exercises).size,
      visitStreak: Number(localStorage.getItem(visitStreakKey)) || 0,
      visitDays
    };
  }

  function getCompletedAchievementIds() {
    const progress = getAchievementProgress();
    return achievementDefinitions
      .filter(achievement => achievement.complete(progress))
      .map(achievement => achievement.id);
  }

  function displayAchievementToast(message) {
    const toast = document.createElement('div');
    toast.id = 'achievementToast';
    toast.className = 'achievement-toast';
    toast.setAttribute('role', 'status');
    toast.setAttribute('aria-live', 'polite');
    toast.textContent = message;
    document.body.appendChild(toast);
    requestAnimationFrame(() => toast.classList.add('show'));
    setTimeout(() => {
      toast.classList.remove('show');
      setTimeout(() => toast.remove(), 350);
    }, 4500);
  }

  try {
    if (localStorage.getItem(achievementStorageKey) === null) {
      localStorage.setItem(achievementStorageKey, JSON.stringify(getCompletedAchievementIds()));
    }
  } catch (error) {
    console.warn('تعذر تهيئة إشعارات الإنجازات:', error);
  }

  window.notifyNewAchievements = function() {
    try {
      const completedIds = getCompletedAchievementIds();
      const notifiedIds = JSON.parse(localStorage.getItem(achievementStorageKey) || '[]');
      const safeNotifiedIds = Array.isArray(notifiedIds) ? notifiedIds : [];
      const newlyCompleted = achievementDefinitions.filter(achievement =>
        completedIds.includes(achievement.id) && !safeNotifiedIds.includes(achievement.id)
      );

      if (newlyCompleted.length === 0) return;

      localStorage.setItem(
        achievementStorageKey,
        JSON.stringify([...new Set([...safeNotifiedIds, ...newlyCompleted.map(item => item.id)])])
      );

      const message = newlyCompleted.length === 1
        ? `🏆 إنجاز جديد! لقد حققت إنجاز «${newlyCompleted[0].title}»`
        : `🏆 إنجازات جديدة! ${newlyCompleted.map(item => `«${item.title}»`).join('، ')}`;
      localStorage.setItem(pendingAchievementToastKey, message);

      if (window.AndroidNotifications
          && typeof window.AndroidNotifications.showAchievementNotification === 'function') {
        try {
          window.AndroidNotifications.showAchievementNotification(message);
        } catch (error) {
          console.error('تعذر إرسال إشعار الإنجاز من Android:', error);
        }
      }
    } catch (error) {
      console.error('تعذر عرض إشعار الإنجاز:', error);
    }
  };

  function showPendingAchievementToast() {
    try {
      const message = localStorage.getItem(pendingAchievementToastKey);
      if (!message) return;
      localStorage.removeItem(pendingAchievementToastKey);
      displayAchievementToast(message);
    } catch (error) {
      console.error('تعذر استعادة إشعار الإنجاز:', error);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function() {
      showPendingAchievementToast();
      window.notifyNewAchievements();
      showPendingAchievementToast();
    }, { once: true });
  } else {
    showPendingAchievementToast();
    window.notifyNewAchievements();
    showPendingAchievementToast();
  }

  const themeModeKey = 'app_theme_mode';
  const systemTheme = window.matchMedia('(prefers-color-scheme: dark)');
  const fontScales = {
    small: 13 / 16,
    medium: 1,
    large: 18 / 16,
    'very-large': 22 / 16
  };
  const originalFontValues = new WeakMap();
  let currentFont = 'medium';

  function applyThemeMode(mode) {
    const themeMode = mode === 'dark' || mode === 'light' ? mode : 'system';
    const isDark = themeMode === 'dark'
      || (themeMode === 'system' && systemTheme.matches);
    if (isDark) {
      document.documentElement.setAttribute('data-theme', 'dark');
    } else {
      document.documentElement.removeAttribute('data-theme');
    }
  }

  window.applyAppThemeMode = applyThemeMode;

  try {
    applyThemeMode(localStorage.getItem(themeModeKey) || 'system');
  } catch (error) {
    applyThemeMode('system');
    console.warn('تعذر تحميل وضع المظهر المحفوظ:', error);
  }

  const handleSystemThemeChange = function() {
    try {
      if ((localStorage.getItem(themeModeKey) || 'system') === 'system') {
        applyThemeMode('system');
      }
    } catch (error) {
      console.warn('تعذر تطبيق مظهر النظام:', error);
    }
  };
  if (typeof systemTheme.addEventListener === 'function') {
    systemTheme.addEventListener('change', handleSystemThemeChange);
  } else if (typeof systemTheme.addListener === 'function') {
    systemTheme.addListener(handleSystemThemeChange);
  }

  function scaleFontDeclarations(style, scale, skipFontSize) {
    for (let i = 0; i < style.length; i++) {
      const property = style[i];
      if (skipFontSize && property === 'font-size') continue;
      if (property !== 'font-size' && !property.startsWith('--font-')) continue;

      let originals = originalFontValues.get(style);
      if (!originals) {
        originals = new Map();
        originalFontValues.set(style, originals);
      }

      if (!originals.has(property)) {
        originals.set(property, style.getPropertyValue(property));
      }

      const original = originals.get(property);
      const scaled = original.replace(/(-?(?:\d+\.?\d*|\.\d+))(px|pt)\b/gi, function(match, value, unit) {
        const scaledValue = Number(value) * scale;
        return `${Number(scaledValue.toFixed(2))}${unit}`;
      });

      if (style.getPropertyValue(property) !== scaled) {
        style.setProperty(property, scaled, style.getPropertyPriority(property));
      }
    }
  }

  function scaleFontStylesheets(scale) {
    function scaleRules(rules) {
      for (let i = 0; i < rules.length; i++) {
        const rule = rules[i];
        if (rule.style) {
          const isFontScaleRoot = /^html\.font-(small|medium|large|very-large)$/.test(rule.selectorText || '');
          scaleFontDeclarations(rule.style, scale, isFontScaleRoot);
        }
        if (rule.cssRules) scaleRules(rule.cssRules);
      }
    }

    for (const stylesheet of document.styleSheets) {
      try {
        scaleRules(stylesheet.cssRules);
      } catch (error) {
        console.warn('تعذر تطبيق حجم الخط على ورقة أنماط:', error);
      }
    }

    document.querySelectorAll('[style]').forEach(function(element) {
      scaleFontDeclarations(element.style, scale, false);
    });
  }

  function applyFontSize(size) {
    const font = Object.prototype.hasOwnProperty.call(fontScales, size) ? size : 'medium';
    const html = document.documentElement;
    currentFont = font;
    html.classList.remove('font-small', 'font-medium', 'font-large', 'font-very-large');
    html.classList.add('font-' + font);
    scaleFontStylesheets(fontScales[font]);
  }

  window.applyAppFontSize = applyFontSize;

  try {
    const savedFont = localStorage.getItem('app_font_size') || 'medium';

    applyFontSize(savedFont);

    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', function() {
        applyFontSize(currentFont);
      }, { once: true });
    }
  } catch (e) {
    console.warn('تعذر تحميل الإعدادات:', e);
  }
})();

/* 🔄 مزامنة فورية بين التبويبات المفتوحة */
window.addEventListener('storage', function(e) {
  if (e.key === 'app_theme_mode') {
    window.applyAppThemeMode(e.newValue || 'system');
  }

  if (e.key === 'app_font_size') {
    window.applyAppFontSize(e.newValue || 'medium');
  }
});

/* 📦 تحميل الدروس والصور في الخلفية عند فتح أي صفحة */
if ('serviceWorker' in navigator) {
  function startFullPrecache() {
    navigator.storage?.persist?.().catch(() => {});
    navigator.serviceWorker.register('./sw.js?v=20261229', { scope: './' })
      .then(() => navigator.serviceWorker.ready)
      .then(registration => {
        registration.active?.postMessage({ type: 'START_FULL_PRECACHE' });
      })
      .catch(error => console.warn('تعذر تهيئة تنزيل الدروس الخلفي:', error));
  }

  window.addEventListener('load', startFullPrecache);
  window.addEventListener('online', startFullPrecache);
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') startFullPrecache();
  });
}