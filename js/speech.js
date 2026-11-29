// Tarayıcının ses tanıma (konuşmayı yazıya çevirme) ve seslendirme özelliklerini sarmalar.
// iPhone'da ikisi de iOS'un kendi motorunu kullanır: ücretsizdir, anahtar/hesap gerekmez.

const SR = () => window.SpeechRecognition || window.webkitSpeechRecognition;

export function recognitionSupported() {
  return !!SR();
}

let active = null;

/**
 * Bir kez dinler. Dönen: { promise, stop }
 * promise -> tanıma alternatifleri dizisi (en olası ilk sırada) veya ses yoksa null.
 * İzin reddi gibi hatalarda promise reddedilir (err.code).
 */
export function listenOnce({ lang = 'tr-TR', onInterim, silenceMs = 1800, maxMs = 20000 } = {}) {
  const Ctor = SR();
  if (!Ctor) {
    const err = new Error('unsupported');
    err.code = 'unsupported';
    return { promise: Promise.reject(err), stop() {} };
  }
  if (active) active.stop();
  const rec = new Ctor();
  rec.lang = lang;
  rec.continuous = false;
  rec.interimResults = true;
  rec.maxAlternatives = 4;

  let alts = [];
  let settled = false;
  let silenceTimer = null;
  let failure = null;
  const hardTimer = setTimeout(() => safeStop(), maxMs);

  function safeStop() {
    try { rec.stop(); } catch { /* zaten durmuş */ }
  }

  const promise = new Promise((resolve, reject) => {
    function finish() {
      if (settled) return;
      settled = true;
      clearTimeout(silenceTimer);
      clearTimeout(hardTimer);
      if (active === handle) active = null;
      if (failure) reject(failure);
      else resolve(alts.length ? alts : null);
    }
    rec.onresult = (e) => {
      let text = '';
      for (let i = 0; i < e.results.length; i++) text += e.results[i][0].transcript + ' ';
      text = text.trim();
      if (!text) return;
      const list = [text];
      if (e.results.length === 1) {
        for (let k = 1; k < e.results[0].length; k++) {
          const t = (e.results[0][k].transcript || '').trim();
          if (t && !list.includes(t)) list.push(t);
        }
      }
      alts = list;
      if (onInterim) onInterim(text);
      // iOS bazen "son" sonucu hiç işaretlemez: bir süre yeni kelime gelmezse biz bitiririz.
      clearTimeout(silenceTimer);
      silenceTimer = setTimeout(safeStop, silenceMs);
    };
    rec.onerror = (e) => {
      const code = e.error || 'error';
      if (code === 'no-speech' || code === 'aborted') return;
      failure = new Error(code);
      failure.code = code;
    };
    rec.onend = finish;
    try {
      rec.start();
    } catch (e) {
      failure = new Error('start-failed');
      failure.code = 'start-failed';
      finish();
    }
  });

  const handle = { promise, stop: safeStop };
  active = handle;
  return handle;
}

export function stopListening() {
  if (active) active.stop();
}

/**
 * Sürekli dinler (uyandırma kelimesi için). Tanıyıcı iOS'ta kendiliğinden durdukça yeniden başlatır,
 * böylece mikrofon "sıcak" kalır ve komutlar daha hızlı yakalanır.
 * onResult(metin): her tamamlanmış cümlede çağrılır. Dönen: { stop }.
 * NOT: Yalnızca uygulama ekranda açıkken çalışır; iPhone arka planda mikrofonu kapatır.
 */
export function startContinuous({ lang = 'tr-TR', onResult, onError } = {}) {
  const Ctor = SR();
  if (!Ctor) { if (onError) onError({ code: 'unsupported' }); return { stop() {} }; }
  let stopped = false;
  let rec = null;
  function cycle() {
    if (stopped) return;
    rec = new Ctor();
    rec.lang = lang;
    rec.continuous = true;
    rec.interimResults = true;
    rec.maxAlternatives = 2;
    rec.onresult = (e) => {
      const r = e.results[e.results.length - 1];
      if (r && r.isFinal) {
        const t = (r[0].transcript || '').trim();
        if (t && onResult) onResult(t);
      }
    };
    rec.onerror = (e) => {
      const code = e.error || 'error';
      if (code === 'not-allowed' || code === 'service-not-allowed') {
        stopped = true;
        if (onError) onError({ code });
      }
    };
    rec.onend = () => { if (!stopped) setTimeout(cycle, 300); };
    try { rec.start(); } catch { if (!stopped) setTimeout(cycle, 600); }
  }
  cycle();
  return { stop() { stopped = true; try { if (rec) rec.stop(); } catch { /* yok */ } } };
}

// ---- seslendirme -------------------------------------------------------------

function trVoice() {
  const voices = window.speechSynthesis ? window.speechSynthesis.getVoices() : [];
  return voices.find((v) => v.lang === 'tr-TR') || voices.find((v) => (v.lang || '').toLowerCase().startsWith('tr')) || null;
}

/** iOS, ilk seslendirmenin bir dokunuş içinde başlamasını ister. İlk dokunuşta çağrılır. */
export function unlockSpeech() {
  if (!window.speechSynthesis) return;
  try {
    const u = new SpeechSynthesisUtterance(' ');
    u.volume = 0;
    window.speechSynthesis.speak(u);
  } catch { /* önemli değil */ }
}

export function stopSpeaking() {
  try { window.speechSynthesis && window.speechSynthesis.cancel(); } catch { /* yok */ }
}

/** Metni Türkçe seslendirir; bitince (veya güvenlik süresi dolunca) çözülür. */
export function speak(text) {
  return new Promise((resolve) => {
    if (!window.speechSynthesis || !text) return resolve();
    let done = false;
    const end = () => { if (!done) { done = true; clearTimeout(guard); resolve(); } };
    const guard = setTimeout(end, Math.max(2500, text.length * 110));
    try {
      window.speechSynthesis.cancel();
      const u = new SpeechSynthesisUtterance(text);
      u.lang = 'tr-TR';
      const v = trVoice();
      if (v) u.voice = v;
      u.onend = end;
      u.onerror = end;
      window.speechSynthesis.speak(u);
    } catch {
      end();
    }
  });
}
