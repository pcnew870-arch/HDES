/* ============================================================
   ⚙️ settings-loader.js
   ملف مشترك: يطبّق الإعدادات (الوضع + حجم الخط) فوراً على كل الصفحات
   ضعه في <head> قبل أي CSS أو سكربت آخر
   ============================================================ */
(function() {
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
    { id: 'all-hadiths', title: 'حفظ جميع الأحاديث', complete: progress => progress.lessons >= 7 },
    { id: 'first-exercise', title: 'حل أول تمرين', complete: progress => progress.exercises >= 1 },
    { id: 'ten-stages', title: 'إنجاز 10 مراحل', complete: progress => progress.total >= 10 },
    { id: 'three-day-streak', title: 'الدخول 3 أيام متتالية', complete: progress => progress.visitStreak >= 3 },
    { id: 'seven-day-streak', title: 'الدخول 7 أيام متتالية', complete: progress => progress.visitStreak >= 7 }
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
    return {
      lessons: new Set(lessons).size,
      exercises: new Set(exercises).size,
      total: new Set(lessons).size + new Set(exercises).size,
      visitStreak: Number(localStorage.getItem(visitStreakKey)) || 0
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