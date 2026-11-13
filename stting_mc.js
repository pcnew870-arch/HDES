/* ============================================================
   ⚙️ settings-loader.js
   ملف مشترك: يطبّق الإعدادات (الوضع + حجم الخط) فوراً على كل الصفحات
   ضعه في <head> قبل أي CSS أو سكربت آخر
   ============================================================ */
(function() {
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