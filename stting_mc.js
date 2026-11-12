/* ============================================================
   ⚙️ settings-loader.js
   ملف مشترك: يطبّق الإعدادات (الوضع + حجم الخط) فوراً على كل الصفحات
   ضعه في <head> قبل أي CSS أو سكربت آخر
   ============================================================ */
(function() {
  const fontScales = { small: 13 / 15, medium: 1, large: 18 / 15 };
  const originalFontValues = new WeakMap();
  let currentFont = 'medium';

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
          const isFontScaleRoot = /^html\.font-(small|medium|large)$/.test(rule.selectorText || '');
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
    html.classList.remove('font-small', 'font-medium', 'font-large');
    html.classList.add('font-' + font);
    scaleFontStylesheets(fontScales[font]);
  }

  window.applyAppFontSize = applyFontSize;

  try {
    const theme = localStorage.getItem('app_theme') || 'light';
    const savedFont = localStorage.getItem('app_font_size') || 'medium';
    const html  = document.documentElement;

    applyFontSize(savedFont);

    // 🌙 الوضع الداكن
    if (theme === 'dark') {
      html.setAttribute('data-theme', 'dark');
    }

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
  const html = document.documentElement;

  if (e.key === 'app_theme') {
    if (e.newValue === 'dark') {
      html.setAttribute('data-theme', 'dark');
    } else {
      html.removeAttribute('data-theme');
    }
  }

  if (e.key === 'app_font_size') {
    window.applyAppFontSize(e.newValue || 'medium');
  }
});