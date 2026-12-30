/* ============================================================
   🚀 تشغيل الدرس
   ============================================================ */

document.getElementById('lessonName').textContent = CONFIG.lessonName;

const img        = document.getElementById('slideImage');
const textEl     = document.getElementById('slideText');
const prevBtn    = document.getElementById('prevBtn');
const nextBtn    = document.getElementById('nextBtn');
const finalMsg   = document.getElementById('finalMessage');
const winOverlay = document.getElementById('winOverlay');
const hadithInfo = document.getElementById('hadithInfo');
const hadithNarrator = document.getElementById('hadithNarrator');
const hadithSource = document.getElementById('hadithSource');
const hadithExplanation = document.getElementById('hadithExplanation');

/* 🎧 عناصر الصوت */
const listenBtn  = document.getElementById('listenBtn');
let memorizeBtn = document.getElementById('memorizeBtn');
const slideAudio = document.getElementById('slideAudio');
let listenWrapper = document.getElementById('listenWrapper');
const textBox = document.querySelector('.text-box');
const contentWrapper = document.querySelector('.content-wrapper');
let speechUtterance = null;

/* 🎉 عنصر صوت الاحتفال */
let winAudio = null;
const winSoundUrl = new URL('../sound/ess.mp3', document.currentScript.src).href;

const totalPages = CONFIG.slides.length;

/* 🔑 مفتاح localStorage لحفظ رقم الصفحة */
const PAGE_KEY = "current_page_" + CONFIG.lessonId;

let currentIndex = 0;

let repeatPanel = document.getElementById('repeatPanel');
let repeatStepNum = document.getElementById('repeatStepNum');
let repeatStepText = document.getElementById('repeatStepText');
let repeatNextBtn = document.getElementById('repeatNextBtn');
let repeatNextIcon = document.getElementById('repeatNextIcon');
let repeatNextLabel = document.getElementById('repeatNextLabel');
let repeatActive = false;
let repeatStage = 0;
let repeatTimer = null;
let repeatPartIndex = 0;
let repeatParts = [];

function ensureMemorizeUi() {
  if (textBox && !memorizeBtn) {
    memorizeBtn = document.createElement('button');
    memorizeBtn.id = 'memorizeBtn';
    memorizeBtn.className = 'memorize-btn';
    memorizeBtn.type = 'button';
    memorizeBtn.innerHTML = '<span>📖</span><span>احفظ</span>';
  }

  if (memorizeBtn) {
    memorizeBtn.onclick = () => {
      if (repeatActive) stopRepeat();
      else startRepeat();
    };
  }

  if (textBox && !repeatPanel) {
    repeatPanel = document.createElement('div');
    repeatPanel.id = 'repeatPanel';
    repeatPanel.className = 'repeat-panel';
    repeatPanel.hidden = true;
    repeatPanel.innerHTML =
      '<div class="repeat-step" id="repeatCurrentStep">' +
      '<span class="step-num" id="repeatStepNum">1</span>' +
      '<span class="step-text" id="repeatStepText">اسمع</span>' +
      '</div>' +
      '<button class="repeat-next-btn" id="repeatNextBtn" type="button" hidden>' +
      '<span id="repeatNextIcon">⏭️</span><span id="repeatNextLabel">أكمل الحفظ</span>' +
      '</button>';
    const hadithInfoElement = textBox.querySelector('#hadithInfo');
    if (hadithInfoElement) textBox.insertBefore(repeatPanel, hadithInfoElement);
    else textBox.appendChild(repeatPanel);
    repeatStepNum = repeatPanel.querySelector('#repeatStepNum');
    repeatStepText = repeatPanel.querySelector('#repeatStepText');
    repeatNextBtn = repeatPanel.querySelector('#repeatNextBtn');
    repeatNextIcon = repeatPanel.querySelector('#repeatNextIcon');
    repeatNextLabel = repeatPanel.querySelector('#repeatNextLabel');
  }
}

/* ============================================================
   📄 عرض الصفحة
   ============================================================ */

function showSlide(index) {
  const slide = CONFIG.slides[index];
  ensureMemorizeUi();
  stopRepeat();
  if (slide.image) {
    img.onerror = () => {
      img.removeAttribute('src');
      img.hidden = true;
      console.warn("تعذر عرض صورة الشريحة:", slide.image);
    };
    img.onload = () => {
      img.hidden = false;
    };
    try {
      img.src = encodeURI(new URL(slide.image, window.location.href).href);
    } catch (_) {
      img.src = slide.image;
    }
    img.hidden = false;
  } else {
    img.removeAttribute('src');
    img.hidden = true;
  }
  textEl.textContent = slide.text;
  textEl.classList.remove('repeat-hidden');

  if (hadithInfo && hadithNarrator && hadithSource && hadithExplanation) {
    const info = slide.hadithInfo;
    const narrator = info && typeof info.narrator === 'string' ? info.narrator.trim() : '';
    const source = info && typeof info.source === 'string' ? info.source.trim() : '';
    const explanation = info && typeof info.explanation === 'string' ? info.explanation.trim() : '';

    hadithNarrator.textContent = narrator;
    hadithSource.textContent = source;
    hadithExplanation.textContent = explanation;

    hadithNarrator.closest('p').hidden = !narrator;
    hadithSource.closest('p').hidden = !source;
    hadithExplanation.closest('p').hidden = !explanation;
    hadithInfo.hidden = !(narrator || source || explanation);
  }

  /* 🔊 وضع زر الاستماع: ملتحم بالمربع في الصفحات العادية، وداخل المربع في الصفحة الأخيرة */
  if (textBox && contentWrapper) {
    if (!listenWrapper && listenBtn) {
      listenWrapper = document.createElement('div');
      listenWrapper.id = 'listenWrapper';
      listenWrapper.className = 'listen-wrapper';
      listenBtn.parentNode.insertBefore(listenWrapper, listenBtn);
      listenWrapper.appendChild(listenBtn);
      if (memorizeBtn) listenWrapper.appendChild(memorizeBtn);
    }

    if (!listenWrapper) return;
    if (memorizeBtn && !listenWrapper.contains(memorizeBtn)) {
      listenWrapper.appendChild(memorizeBtn);
    }
    const isLastPage = index === totalPages - 1;
    if (isLastPage) {
      textBox.insertBefore(listenWrapper, hadithInfo);
      contentWrapper.classList.remove('has-listen-below');
    } else {
      contentWrapper.insertBefore(listenWrapper, textBox.nextSibling);
      contentWrapper.classList.add('has-listen-below');
    }
  }

  /* 🎧 إعداد صوت الصفحة الجديدة */
  loadSlideAudio(slide.audio);

  prevBtn.disabled = (index === 0);

  if (index === totalPages - 1) {
    nextBtn.textContent = CONFIG.finishButtonText;
    nextBtn.classList.add('finish');
    nextBtn.classList.remove('next');
  } else {
    nextBtn.textContent = "التالي ←";
    nextBtn.classList.add('next');
    nextBtn.classList.remove('finish');
  }

  /* ✅ نص أسفل الصفحة (متغير حسب كل صفحة) */
  if (finalMsg) {
    finalMsg.textContent = slide.footer || '';
    finalMsg.classList.toggle('show', !!slide.footer);
  }

  currentIndex = index;

  /* 💾 احفظ رقم الصفحة */
  try {
    localStorage.setItem(PAGE_KEY, String(index));
  } catch(_) {}

  /* 🎨 تأثير الظهور */
  const w = document.querySelector('.content-wrapper');
  w.style.animation = 'none'; void w.offsetWidth;
  w.style.animation = 'fadeIn 0.45s ease';
}

/* ============================================================
   🎧 إدارة صوت الصفحة
   ============================================================ */

function loadSlideAudio(src) {
  /* 🛑 أوقف الصوت الحالي */
  try {
    slideAudio.pause();
    slideAudio.currentTime = 0;
  } catch(_) {}
  stopSpeech();

  slideAudio.src = src || "";

  /* 🔄 أعد الزر لحالته الافتراضية */
  updateListenBtn(false);
}

function updateListenBtn(isPlaying) {
  const icon  = listenBtn.querySelector('.listen-icon');
  const label = listenBtn.querySelector('.listen-label');

  if (isPlaying) {
    icon.textContent  = "⏸️";
    label.textContent = "إيقاف";
    listenBtn.classList.add('playing');
  } else {
    icon.textContent  = "🔊";
    label.textContent = "اسمع";
    listenBtn.classList.remove('playing');
  }
}

function stopSpeech() {
  if ('speechSynthesis' in window) {
    window.speechSynthesis.cancel();
  }
  speechUtterance = null;
}

function startSpeech(text, onEnd, rateOverride) {
  if (!('speechSynthesis' in window) || !text) {
    if (typeof onEnd === 'function') onEnd();
    updateListenBtn(false);
    return;
  }

  stopSpeech();
  speechUtterance = new SpeechSynthesisUtterance(text);
  speechUtterance.lang = 'ar-SA';
  if (window.speechSynthesis && typeof window.speechSynthesis.getVoices === 'function') {
    const voices = window.speechSynthesis.getVoices();
    const arabicVoice = voices.find(voice => /^ar(?:-|_)/i.test(voice.lang))
      || voices.find(voice => typeof voice.lang === 'string' && voice.lang.toLowerCase().startsWith('ar'));
    if (arabicVoice) speechUtterance.voice = arabicVoice;
  }
  speechUtterance.rate = (typeof rateOverride === 'number')
    ? Math.max(0.82, Math.min(1, rateOverride))
    : 0.85;
  speechUtterance.pitch = 1;
  speechUtterance.volume = 1;
  speechUtterance.onend = () => {
    speechUtterance = null;
    if (typeof onEnd === 'function') onEnd();
    updateListenBtn(false);
  };
  window.speechSynthesis.speak(speechUtterance);
  updateListenBtn(true);
}

/* 🖱️ زر الاستماع: تشغيل / إيقاف */
listenBtn.onclick = () => {
  if (!slideAudio.src) return;

  if (speechUtterance) {
    stopSpeech();
    updateListenBtn(false);
  } else if (!slideAudio.paused) {
    slideAudio.pause();
    stopSpeech();
    updateListenBtn(false);
  } else {
    slideAudio.play().then(() => {
      updateListenBtn(true);
    }).catch(() => {
      startSpeech(CONFIG.slides[currentIndex].text);
    });
  }
};

/* 🔁 عند انتهاء الصوت تلقائيًا */
slideAudio.addEventListener('ended', () => updateListenBtn(false));

/* ============================================================
   🆕 نظام الحفظ والتكرار
   ============================================================ */
function stopRepeat() {
  repeatActive = false;
  repeatStage = 0;
  repeatPartIndex = 0;
  repeatParts = [];
  if (repeatTimer) {
    clearTimeout(repeatTimer);
    repeatTimer = null;
  }
  if ('speechSynthesis' in window) window.speechSynthesis.cancel();
  try { slideAudio.pause(); slideAudio.currentTime = 0; } catch(_) {}
  if (repeatPanel) repeatPanel.hidden = true;
  if (repeatNextBtn) repeatNextBtn.hidden = true;
  if (memorizeBtn) memorizeBtn.classList.remove('active');
  if (textEl) textEl.classList.remove('repeat-hidden');
}

function startRepeat() {
  const slide = CONFIG.slides[currentIndex];
  if (!slide) return;
  try { slideAudio.pause(); slideAudio.currentTime = 0; } catch(_) {}
  stopSpeech();
  repeatActive = true;
  memorizeBtn.classList.add('active');
  repeatPanel.hidden = false;
  repeatNextBtn.hidden = false;
  showRepeatStage(1);

  if (slide.audio) {
    slideAudio.src = slide.audio;
    slideAudio.currentTime = 0;
    slideAudio.play().catch(() => startSpeech(slide.text));
  } else {
    startSpeech(slide.text);
  }
}

function showRepeatStage(stage) {
  repeatStage = stage;
  repeatNextBtn.hidden = false;
  if (stage === 1) {
    repeatStepNum.textContent = "1";
    repeatStepText.textContent = "اسمع";
    repeatNextLabel.textContent = "أكمل الحفظ";
    repeatNextIcon.textContent = "⏭️";
    repeatNextBtn.onclick = enterStage2;
  } else if (stage === 2) {
    repeatStepNum.textContent = "2";
    repeatStepText.textContent = "كرر ورائي";
    repeatNextLabel.textContent = "أكمل الحفظ";
    repeatNextIcon.textContent = "⏭️";
    repeatNextBtn.onclick = enterStage3;
  } else if (stage === 3) {
    repeatStepNum.textContent = "3";
    repeatStepText.textContent = "كرره على الحاضر";
    repeatNextLabel.textContent = "أكمل الحفظ";
    repeatNextIcon.textContent = "⏭️";
    repeatNextBtn.onclick = enterStage3b;
  } else if (stage === 3.5) {
    repeatStepNum.textContent = "3";
    repeatStepText.textContent = "كرره على الحاضر مرة أخرى 😊";
    repeatNextLabel.textContent = "أكمل الحفظ";
    repeatNextIcon.textContent = "⏭️";
    repeatNextBtn.onclick = enterStage4;
  } else if (stage === 4) {
    repeatStepNum.textContent = "4";
    repeatStepText.textContent = "كرره على الغائب";
    repeatNextLabel.textContent = "أتممت الحفظ";
    repeatNextIcon.textContent = "🎉";
    repeatNextBtn.onclick = stopRepeat;
  }
}

function enterStage2() {
  if (!repeatActive) return;
  try { slideAudio.pause(); slideAudio.currentTime = 0; } catch(_) {}
  stopSpeech();
  const slide = CONFIG.slides[currentIndex];
  showRepeatStage(2);

  // تشغيل ملف الصوت نفسه الذي يستخدمه زر "اسمع" وبسرعته الطبيعية.
  if (slide.audio) {
    slideAudio.src = slide.audio;
    slideAudio.currentTime = 0;
    slideAudio.play().catch(() => {
      startSpeech(slide.text || "", null, 1);
    });
    return;
  }

  startSpeech(slide.text || "", null, 1);
}

function splitTextByStopPoints(text, stopPoints) {
  if (!text) return [];
  const words = text.split(/\s+/).filter(word => word.length > 0);
  if (!words.length) return [];
  const result = [];
  let start = 0;
  stopPoints.forEach(point => {
    const end = Math.min((point.index || 0) + 1, words.length);
    if (end > start) {
      const part = words.slice(start, end).join(" ").trim();
      if (part) result.push({ text: part, pauseAfter: point.pauseAfter || 0 });
      start = end;
    }
  });
  if (start < words.length) {
    const remaining = words.slice(start).join(" ").trim();
    if (remaining) result.push({ text: remaining, pauseAfter: 0 });
  }
  return result;
}

function runStage2WithStopPoints(slowRate) {
  if (!repeatActive || repeatPartIndex >= repeatParts.length) return;
  const part = repeatParts[repeatPartIndex];
  startSpeech(part.text, () => {
    if (!repeatActive) return;
    const advance = () => {
      repeatPartIndex++;
      runStage2WithStopPoints(slowRate);
    };
    if (part.pauseAfter > 0) {
      repeatTimer = setTimeout(advance, part.pauseAfter * 1000);
    } else {
      advance();
    }
  }, slowRate);
}

function enterStage3() {
  if (!repeatActive) return;
  textEl.classList.remove("repeat-hidden");
  showRepeatStage(3);
}

function enterStage3b() {
  if (!repeatActive) return;
  try { slideAudio.pause(); slideAudio.currentTime = 0; } catch(_) {}
  stopSpeech();
  textEl.classList.remove("repeat-hidden");
  showRepeatStage(3.5);
}

function enterStage4() {
  if (!repeatActive) return;
  try { slideAudio.pause(); slideAudio.currentTime = 0; } catch(_) {}
  stopSpeech();
  textEl.classList.add("repeat-hidden");
  showRepeatStage(4);
}

/* ============================================================
   🎉 تشغيل تأثير الفوز
   ============================================================ */

function playWinSound() {
  try {
    // أنشئ عنصر الصوت مرة واحدة فقط
    if (!winAudio) {
      winAudio = new Audio(CONFIG.winSound || winSoundUrl);
      winAudio.preload = 'auto';
    }
    winAudio.currentTime = 0;
    winAudio.volume = (typeof CONFIG.winSoundVolume === 'number')
      ? Math.max(0, Math.min(1, CONFIG.winSoundVolume))
      : 0.9;

    const p = winAudio.play();
    if (p && p.catch) {
      p.catch((err) => console.warn('⚠️ تعذر تشغيل صوت الاحتفال:', err));
    }
  } catch (err) {
    console.warn('⚠️ خطأ في صوت الاحتفال:', err);
  }
}

function stopWinSound() {
  if (winAudio) {
    try {
      winAudio.pause();
      winAudio.currentTime = 0;
    } catch (_) {}
  }
}

function showWinCelebration(callback) {
  const winTextEl = winOverlay.querySelector('.win-text');
  winTextEl.textContent = CONFIG.winText;

  createConfetti(winOverlay);
  winOverlay.classList.add('show');

  // 🔊 شغّل صوت الاحتفال
  playWinSound();

  setTimeout(() => {
    winOverlay.classList.remove('show');
    // 🛑 أوقف الصوت عند إغلاق الطبقة
    stopWinSound();
    if (typeof callback === 'function') callback();
  }, CONFIG.winDuration);
}

/* 🎊 إنشاء قصاصات الاحتفال */
function createConfetti(container) {
  const colors = ['#ffd54f', '#ff7043', '#4caf50', '#42a5f5', '#ab47bc', '#ffffff'];
  const count = 60;

  for (let i = 0; i < count; i++) {
    const c = document.createElement('div');
    c.className = 'confetti';
    c.style.left = Math.random() * 100 + '%';
    c.style.background = colors[Math.floor(Math.random() * colors.length)];
    c.style.animationDuration = (1.8 + Math.random() * 1.6) + 's';
    c.style.animationDelay = (Math.random() * 0.5) + 's';
    c.style.transform = `rotate(${Math.random() * 360}deg)`;
    c.style.borderRadius = Math.random() > 0.5 ? '2px' : '50%';
    container.appendChild(c);

    setTimeout(() => c.remove(), 4000);
  }
}

/* ============================================================
   🖱️ أزرار التنقل
   ============================================================ */

prevBtn.onclick = () => {
  if (currentIndex > 0) showSlide(currentIndex - 1);
};

nextBtn.onclick = () => {
  if (currentIndex < totalPages - 1) {
    showSlide(currentIndex + 1);
    return;
  }

  /* 🔒 عطّل الزر لمنع الضغط المتكرر */
  nextBtn.disabled = true;

  /* 🛑 أوقف صوت الصفحة */
  try {
    slideAudio.pause();
    slideAudio.currentTime = 0;
  } catch(_) {}
  updateListenBtn(false);
  stopRepeat();

  /* 🎊 شغّل تأثير الفوز ثم انتقل */
  showWinCelebration(() => {
    /* 🧹 امسح رقم الصفحة */
    try { localStorage.removeItem(PAGE_KEY); } catch(_) {}

    /* 🏆 سجّل الدرس كمكتمل */
    markLessonAsSolved(CONFIG.lessonId);
    if (typeof window.notifyNewAchievements === 'function') window.notifyNewAchievements();

    /* 🏁 انتقل */
    window.location.href = CONFIG.finishRedirectUrl;
  });
};

/* ============================================================
   🔙 زر الخروج
   ============================================================ */

document.getElementById('exitBtn').onclick = () => {
  if (!confirm(CONFIG.exitConfirmMessage)) return;

  try {
    slideAudio.pause();
    slideAudio.currentTime = 0;
  } catch(_) {}
  stopRepeat();
  stopWinSound();

  try {
    localStorage.removeItem(PAGE_KEY);
    console.log("✅ تم مسح الصفحة المحفوظة");
  } catch(_) {}

  window.location.href = CONFIG.exitUrl;
};

/* ============================================================
   🏆 تسجيل الدرس كمكتمل
   ============================================================ */

function markLessonAsSolved(lessonId) {
  try {
    let solvedList = [];
    try {
      solvedList = JSON.parse(localStorage.getItem(CONFIG.solvedListKey) || "[]");
    } catch (_) { solvedList = []; }

    if (solvedList.includes(lessonId)) {
      console.log("🔒 تم حل هذا الدرس من قبل");
      return;
    }

    solvedList.push(lessonId);
    localStorage.setItem(CONFIG.solvedListKey, JSON.stringify(solvedList));

    const current  = parseInt(localStorage.getItem(CONFIG.lessonsStagesKey) || "0", 10);
    const newCount = current + 1;
    localStorage.setItem(CONFIG.lessonsStagesKey, String(newCount));

    console.log("✅ تم تسجيل الدرس:", lessonId, "| الإجمالي:", newCount);
  } catch (e) {
    console.error("markLessonAsSolved error:", e);
  }
}

/* ============================================================
   🔊 صوت الأزرار (لكل الأزرار ما عدا زر الاستماع)
   ============================================================ */

document.addEventListener('click', (e) => {
  const btn = e.target.closest('button');
  if (!btn || btn.disabled) return;
  if (btn.id === 'listenBtn') return;

  const s = document.getElementById('clickSound');
  if (!s) return;
  s.currentTime = 0;
  s.play().catch(() => {});
}, true);

/* ============================================================
   🚀 ابدأ من الصفحة الأولى عند فتح الدرس
   ============================================================ */

(function init() {
  try {
    localStorage.removeItem(PAGE_KEY);
  } catch(_) {}

  console.log("📖 بدء الدرس من الصفحة الأولى");
  showSlide(0);
})();