// Sesli Asistan — arayüz ve konuşma akışı.

import { loadState, saveState, defaultState } from './storage.js';
import { parse, parseBest, yesNo, findContact, detectWake } from './nlu.js';
import { buildAction } from './actions.js';
import { APPS } from './apps.js';
import { learn, applyWordMap, profileSummary, emptyProfile } from './profile.js';
import { parseVCards } from './vcard.js';
import { listenOnce, stopListening, startContinuous, speak, stopSpeaking, unlockSpeech, recognitionSupported } from './speech.js';
import { TRAINING_SENTENCES } from './training.js';
import { capitalize } from './text.js';
import { ask as askGemini } from './gemini.js';

let S = loadState();
const persist = () => saveState(S);

// Gemini sohbet geçmişi (bağlam için son birkaç tur). Komutlar buraya girmez.
let chatHistory = [];
let aiBusy = false;

const $ = (sel, root = document) => root.querySelector(sel);

/** Güvenli DOM üretici: metinler her zaman textContent olarak eklenir. */
function h(tag, attrs = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === false || v == null) continue;
    if (k === 'class') el.className = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'value') el.value = v;
    else if (k === 'checked') el.checked = !!v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const kid of kids.flat()) {
    if (kid == null || kid === false) continue;
    el.append(kid.nodeType ? kid : document.createTextNode(String(kid)));
  }
  return el;
}

const allApps = () => [...S.customApps, ...APPS];
const ctx = () => ({ contacts: S.contacts, apps: allApps(), commands: S.commands, profile: S.profile });

// ---- sekmeler ----------------------------------------------------------------

const renderers = { contacts: renderContacts, training: renderTraining, settings: renderSettings };

function showView(name) {
  document.querySelectorAll('.view').forEach((v) => v.classList.toggle('active', v.id === 'view-' + name));
  document.querySelectorAll('.tabs button').forEach((b) => b.classList.toggle('active', b.dataset.view === name));
  if (name !== 'assistant') { stopListening(); stopSpeaking(); }
  if (renderers[name]) renderers[name]();
}
document.querySelectorAll('.tabs button').forEach((b) => b.addEventListener('click', () => showView(b.dataset.view)));

// ---- asistan -----------------------------------------------------------------

const logEl = $('#log');
const micEl = $('#mic');
const statusEl = $('#status');
const interimEl = $('#interim');
const noticeEl = $('#notice');

let pending = null; // { type: 'confirm' | 'body' | 'contact' | 'choose', ... }
let listening = false;
let lastReply = '';

// Uyandırma kelimesi ("Loki") modu
let wakeOn = false;
let wakeHandle = null;
let awaitingCommand = false;
let awaitTimer = null;

const STATUS = { idle: 'Hazır', listening: 'Dinliyorum…', thinking: 'Düşünüyorum…', speaking: 'Konuşuyorum…' };

function setMode(mode) {
  micEl.className = 'mic ' + (mode === 'idle' ? '' : mode);
  micEl.setAttribute('aria-label', mode === 'listening' ? 'Dinlemeyi durdur' : 'Konuşmak için dokun');
  statusEl.textContent = mode === 'idle' && wakeOn ? `“${wakePhrase()}” demenizi bekliyorum…` : STATUS[mode];
  // Boşta ve wake açıksa sürekli dinlemeyi sürdür; başka her kipte duraklat (kendi sesini duymasın).
  if (mode === 'idle') resumeWake(); else pauseWake();
}

function wakePhrase() {
  return (S.settings.wakeWord || 'Loki').trim() || 'Loki';
}

function resumeWake() {
  if (!wakeOn || wakeHandle || document.visibilityState !== 'visible') return;
  wakeHandle = startContinuous({
    onResult: onWakeResult,
    onError: (e) => {
      if (e.code === 'unsupported') return setWake(false);
      micError(e); setWake(false);
    },
  });
}

function pauseWake() {
  if (wakeHandle) { wakeHandle.stop(); wakeHandle = null; }
}

/** Sürekli dinlemede duyulan her cümle buraya gelir. */
function onWakeResult(text) {
  if (listening || aiBusy) return;
  // Bir soru bekleniyorsa ya da "Loki" dedikten sonra komut bekleniyorsa: doğrudan işle.
  if (pending || awaitingCommand) {
    awaitingCommand = false;
    clearTimeout(awaitTimer);
    handleUtterance([text], true);
    return;
  }
  const w = detectWake(text, S.profile, wakePhrase());
  if (!w) return; // uyandırma kelimesi yok: görmezden gel
  unlockSpeech();
  if (w.command) {
    handleUtterance([w.command], true);
  } else {
    awaitingCommand = true;
    clearTimeout(awaitTimer);
    awaitTimer = setTimeout(() => { awaitingCommand = false; }, 9000);
    bot('Efendim?');
  }
}

function setWake(on) {
  wakeOn = on;
  S.settings.wake = on;
  persist();
  updateWakeUI();
  if (on) { unlockSpeech(); resumeWake(); } else { pauseWake(); awaitingCommand = false; }
}

function updateWakeUI() {
  const btn = $('#wake');
  if (btn) {
    btn.classList.toggle('on', wakeOn);
    btn.textContent = wakeOn ? `🟢 “${wakePhrase()}” dinleniyor — kapat` : `👂 “${wakePhrase()}” ile çağır`;
  }
  if (!listening && !aiBusy) setMode('idle');
}

function scrollLog() {
  logEl.scrollTop = logEl.scrollHeight;
}

function addUser(text, viaVoice) {
  const bubble = h('div', { class: 'bubble user' }, text);
  if (viaVoice) {
    bubble.append(h('button', { class: 'fix', type: 'button', onclick: () => correct(text) }, 'Yanlış anlaşıldı mı? Düzelt'));
  }
  logEl.append(bubble);
  scrollLog();
}

/** Asistanın yanıtını yazar ve (açıksa) seslendirir. */
async function bot(text, { buttons = [] } = {}) {
  const bubble = h('div', { class: 'bubble bot' }, text);
  if (buttons.length) bubble.append(h('div', { class: 'row' }, buttons));
  logEl.append(bubble);
  scrollLog();
  lastReply = text;
  if (S.settings.tts) {
    setMode('speaking');
    await speak(text);
  }
  setMode('idle');
}

function navigate(url) {
  if (typeof window.__navHook === 'function') return window.__navHook(url);
  window.location.href = url;
}

/** Gemini akıllı yanıtı açık ve anahtar girilmiş mi? */
function aiReady() {
  return !!(S.settings.ai && S.settings.geminiKey);
}

/** Soruyu Gemini'ye sorar, yanıtı yazıp seslendirir. Komutlar buraya değil, yerel çözücüye gider. */
async function answerWithAI(question) {
  if (aiBusy) return;
  aiBusy = true;
  setMode('thinking');
  chatHistory.push({ role: 'user', text: question });
  if (chatHistory.length > 8) chatHistory = chatHistory.slice(-8);
  let res;
  try {
    res = await askGemini({
      key: S.settings.geminiKey,
      model: S.settings.geminiModel || undefined,
      history: chatHistory,
      onModel: (m) => { S.settings.geminiModel = m; persist(); },
    });
  } finally {
    aiBusy = false;
  }
  if (res.error) {
    chatHistory.pop();
    if (res.error.code === 'abort') { setMode('idle'); return; }
    const buttons = [h('a', { class: 'btn small', href: buildAction({ intent: 'search', platform: 'google', query: question }).url }, 'İnternette ara')];
    if (res.error.code === 'key') buttons.unshift(h('button', { class: 'btn small primary', type: 'button', onclick: () => showView('settings') }, 'Anahtar ekle'));
    return bot(res.error.message || 'Gemini yanıt veremedi.', { buttons });
  }
  chatHistory.push({ role: 'assistant', text: res.text });
  return bot(res.text);
}

/** İşlemi çalıştırır: önce söyler, sonra ilgili uygulamayı açar. Düğme, otomatik açılmazsa diye durur. */
async function run(action) {
  if (/^\s*(javascript|data|vbscript):/i.test(action.url)) return bot('Bu adres türü güvenlik nedeniyle açılamaz.');
  const link = h('a', { class: 'btn primary', href: action.url }, '▶ ' + action.title);
  await bot(action.say, { buttons: [link] });
  navigate(action.url);
}

function yesNoButtons() {
  return [
    h('button', { class: 'btn primary small', type: 'button', onclick: () => handleUtterance(['evet'], false) }, 'Evet'),
    h('button', { class: 'btn small', type: 'button', onclick: () => handleUtterance(['hayır'], false) }, 'Hayır'),
  ];
}

const HELP = 'Şunları söyleyebilirsiniz: “Annemi ara”. “Ayşe\'ye mesaj gönder, yarın geliyorum”. '
  + '“WhatsApp\'tan Ahmet\'e yaz, neredesin”. “Instagram\'ı aç”. “YouTube\'da kedi videoları ara”. '
  + '“Eczaneye yol tarifi ver”. “Saat kaç”. Akıllı yanıtlar açıksa her soruyu da sorabilirsiniz: “Yarın hava nasıl?”, “Zeytinyağı neden faydalı?”.';

function confirmText(r) {
  const name = r.contact ? r.contact.name : r.number;
  switch (r.intent) {
    case 'call': return `${name} aransın mı?`;
    case 'message': return `${name} için mesaj: “${r.body}”. Göndereyim mi?`;
    case 'email': return `${name} için e-posta: “${r.body}”. Göndereyim mi?`;
    case 'open': return `${r.app.name} açılsın mı?`;
    case 'custom': return `“${r.command.phrase}” çalıştırılsın mı?`;
    default: return 'Devam edeyim mi?';
  }
}

/** Çözümlenmiş komutu yürütür; eksik bilgi varsa sorar. */
async function proceed(r) {
  switch (r.intent) {
    case 'none': return;
    case 'time':
      return bot(`Saat ${new Date().toLocaleTimeString('tr-TR', { hour: '2-digit', minute: '2-digit' })}.`);
    case 'date':
      return bot(`Bugün ${new Date().toLocaleDateString('tr-TR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}.`);
    case 'help': return bot(HELP);
    case 'cancel': return bot('Tamam.');
    case 'repeat': return bot(lastReply || 'Tekrar edecek bir şey yok.');
    case 'unknown':
      if (aiReady()) return answerWithAI(r.text);
      return bot(`Bunu anlayamadım: “${r.text}”. Örnekler için “yardım” deyin.`, {
        buttons: [h('a', { class: 'btn small', href: buildAction({ intent: 'search', platform: 'google', query: r.text }).url }, 'İnternette ara')],
      });
    case 'search':
      // Soru biçimindeki ("… nedir") aramaları, anahtar varsa Gemini yanıtlar; değilse internette arar.
      if (r.ask && aiReady()) return answerWithAI(r.query);
      break;
    default:
  }

  const needsPerson = ['call', 'message', 'email'].includes(r.intent);

  if (needsPerson && r.ambiguous) {
    pending = { type: 'choose', result: r, options: r.ambiguous };
    const pick = (c) => () => { pending = null; proceed({ ...r, contact: c, ambiguous: null, exact: true }); };
    return bot('Birden fazla kişi buldum. Hangisi?', {
      buttons: r.ambiguous.map((c) => h('button', { class: 'btn small', type: 'button', onclick: pick(c) }, c.name)),
    });
  }

  if (needsPerson && !r.contact && !r.number) {
    if (!S.contacts.length) {
      return bot('Henüz kayıtlı kişi yok. Önce Kişiler bölümünden kişi ekleyin.', {
        buttons: [h('button', { class: 'btn small primary', type: 'button', onclick: () => showView('contacts') }, 'Kişi ekle')],
      });
    }
    if (r.intent === 'call' && r.query) {
      pending = { type: 'confirm', action: buildAction({ intent: 'search', platform: 'google', query: r.query }) };
      return bot(`Kişilerde “${r.query}” bulunamadı. İnternette arayayım mı?`, { buttons: yesNoButtons() });
    }
    pending = { type: 'contact', result: r };
    return bot(r.intent === 'call' ? 'Kimi arayayım?' : 'Kime göndereyim?');
  }

  if ((r.intent === 'message' || r.intent === 'email') && !r.body) {
    pending = { type: 'body', result: r };
    return bot(`${r.contact.name} için ne yazayım?`);
  }
  if (r.body) r = { ...r, body: capitalize(applyWordMap(r.body, S.profile)) };

  const action = buildAction(r, S.settings);
  if (action.error) return bot(action.error);

  const risky = ['call', 'message', 'email'].includes(r.intent);
  const unsure = r.exact === false && (risky || r.intent === 'open' || r.intent === 'custom');
  if (unsure || (risky && S.settings.confirmAlways)) {
    pending = { type: 'confirm', action };
    return bot(confirmText(r), { buttons: yesNoButtons() });
  }
  return run(action);
}

async function answerPending(text) {
  const pd = pending;
  // Mesaj metni beklenirken "hayır, gelmiyorum" bir iptal değil, mesajın kendisidir.
  const yn = pd.type === 'body' ? null : yesNo(text, S.profile);
  if (yn === 'no' || parse(text, ctx()).intent === 'cancel') {
    pending = null;
    await bot('İptal edildi.');
    return true;
  }
  if (pd.type === 'confirm') {
    pending = null;
    if (yn !== 'yes') return false; // yeni bir komut olabilir
    await run(pd.action);
    return true;
  }
  if (pd.type === 'body') {
    pending = null;
    await proceed({ ...pd.result, body: text });
    return true;
  }
  const pool = pd.type === 'choose' ? pd.options : S.contacts;
  const who = findContact(text, pool, S.profile);
  if (who.contact || who.ambiguous) {
    pending = null;
    await proceed({ ...pd.result, contact: who.contact, ambiguous: who.ambiguous, exact: pd.type === 'choose' ? true : who.exact });
  } else {
    await bot(`“${text}” kişilerde bulunamadı. Tekrar söyleyin ya da “iptal” deyin.`);
  }
  return true;
}

async function handleUtterance(alts, viaVoice) {
  const text = alts[0];
  addUser(text, viaVoice);
  setMode('thinking');
  try {
    if (!pending || !(await answerPending(text))) {
      await proceed(parseBest(alts, ctx()));
    }
  } finally {
    setMode('idle');
  }
  // Wake modunda sürekli dinleme zaten sürüyor (setMode idle ile). Değilse: soru sonrası ya da
  // eller serbest kipte yeniden dinle.
  if (viaVoice && !wakeOn && (pending || S.settings.handsFree) && document.visibilityState === 'visible') startListening(true);
}

/** Kullanıcı yanlış anlaşılan cümleyi düzeltir: asistan bu farktan öğrenir. */
function correct(heard) {
  const meant = window.prompt('Aslında ne demiştiniz? Yazın, bir dahaki sefere daha iyi anlayayım.', heard);
  if (!meant || meant.trim() === heard.trim()) return;
  learn(S.profile, meant, heard);
  persist();
  pending = null;
  handleUtterance([meant.trim()], false);
}

const MIC_HELP = 'Bu arada alttaki kutuya yazabilir ya da klavyedeki mikrofon tuşuyla dikte edebilirsiniz.';

function micError(err) {
  const code = err && err.code;
  let msg;
  if (code === 'unsupported') {
    msg = 'Bu tarayıcıda ses tanıma yok. iPhone\'da sayfayı Safari ile açın. ' + MIC_HELP;
  } else if (code === 'not-allowed' || code === 'service-not-allowed') {
    msg = 'Mikrofon ya da ses tanıma izni yok. Ayarlar → Uygulamalar → Safari → Mikrofon\'u “İzin Ver” yapın ve '
      + 'Ayarlar → Genel → Klavye → Dikte\'nin açık olduğunu kontrol edin. Ana ekran simgesinden açtıysanız ve '
      + 'çalışmıyorsa sayfayı Safari\'de açın. ' + MIC_HELP;
  } else if (code === 'network') {
    msg = 'Ses tanıma için internet bağlantısı gerekiyor. ' + MIC_HELP;
  } else {
    msg = 'Mikrofon başlatılamadı, tekrar dokunun. ' + MIC_HELP;
  }
  noticeEl.textContent = msg;
  noticeEl.hidden = false;
}

/** auto: asistan bir sorudan sonra kendiliğinden dinlemeye geçiyorsa true. */
async function startListening(auto = false) {
  if (listening) return;
  stopSpeaking();
  listening = true;
  noticeEl.hidden = true;
  setMode('listening');
  interimEl.textContent = 'Dinliyorum…';
  let alts = null;
  let autoFailed = false;
  try {
    // Daha hızlı yanıt için sessizlik eşiği kısa tutuldu.
    alts = await listenOnce({ silenceMs: 1200, onInterim: (t) => { interimEl.textContent = t; } }).promise;
  } catch (err) {
    // iPhone, dokunuş olmadan mikrofonu açmayı reddedebilir: bu bir izin sorunu değildir.
    if (auto) autoFailed = true; else micError(err);
  }
  listening = false;
  interimEl.textContent = autoFailed ? 'Yanıtlamak için mikrofona dokunun.' : '';
  setMode('idle');
  if (alts) await handleUtterance(alts, true);
}

let wakeLock = null;
async function keepAwake() {
  if (!S.settings.handsFree || wakeLock || !navigator.wakeLock) return;
  try {
    wakeLock = await navigator.wakeLock.request('screen');
    wakeLock.addEventListener('release', () => { wakeLock = null; });
  } catch { /* desteklenmiyor */ }
}

micEl.addEventListener('click', () => {
  unlockSpeech();
  keepAwake();
  if (listening) stopListening();
  else startListening();
});

const wakeBtn = $('#wake');
if (wakeBtn) {
  wakeBtn.addEventListener('click', () => { keepAwake(); setWake(!wakeOn); });
  updateWakeUI();
}

$('#typed').addEventListener('submit', (e) => {
  e.preventDefault();
  const input = $('#typed-input');
  const text = input.value.trim();
  if (!text) return;
  input.value = '';
  unlockSpeech();
  stopListening();
  handleUtterance([text], false);
});

function renderWelcome() {
  const examples = ['Annemi ara', 'Ayşe\'ye mesaj gönder yarın geliyorum', 'Instagram\'ı aç', 'YouTube\'da kedi videoları ara', 'Yarın hava nasıl', 'Saat kaç'];
  const steps = h('div', { class: 'card' },
    h('h2', {}, 'Hoş geldiniz'),
    h('p', {}, 'Mikrofona dokunun ve ne istediğinizi söyleyin. İlk kullanımda:'),
    h('div', { class: 'row' },
      h('button', { class: 'btn small', type: 'button', onclick: () => showView('contacts') }, '1. Kişileri ekle'),
      h('button', { class: 'btn small', type: 'button', onclick: () => showView('training') }, '2. Ses eğitimini yap'),
    ),
    h('p', { class: 'hint', style: 'margin-top:12px' }, 'Örnek komutlar (dokunarak deneyin):'),
    h('div', { class: 'chips' }, examples.map((ex) => h('button', {
      class: 'btn small', type: 'button', onclick: () => { unlockSpeech(); handleUtterance([ex], false); },
    }, ex))),
  );
  logEl.append(steps);
  if (!recognitionSupported()) micError({ code: 'unsupported' });
}

// ---- kişiler -----------------------------------------------------------------

let editing = null; // null | { index: number | -1 }
let contactFilter = '';

function contactForm(contact, index) {
  const c = contact || { name: '', aliases: [], phone: '', email: '' };
  const name = h('input', { id: 'c-name', type: 'text', value: c.name, placeholder: 'Örn. Annem', autocapitalize: 'words' });
  const aliases = h('input', { id: 'c-aliases', type: 'text', value: (c.aliases || []).join(', '), placeholder: 'Örn. anne, anneciğim' });
  const phone = h('input', { id: 'c-phone', type: 'tel', value: c.phone || '', placeholder: '0555 123 45 67' });
  const email = h('input', { id: 'c-email', type: 'email', value: c.email || '', placeholder: 'isteğe bağlı' });
  const save = () => {
    const item = {
      name: name.value.trim(),
      aliases: aliases.value.split(',').map((s) => s.trim()).filter(Boolean),
      phone: phone.value.trim(),
      email: email.value.trim(),
    };
    if (!item.name || (!item.phone && !item.email)) {
      window.alert('Ad ve telefon (ya da e-posta) gerekli.');
      return;
    }
    if (index >= 0) S.contacts[index] = item; else S.contacts.push(item);
    S.contacts.sort((a, b) => a.name.localeCompare(b.name, 'tr'));
    persist();
    editing = null;
    renderContacts();
  };
  return h('form', { class: 'card', onsubmit: (e) => { e.preventDefault(); save(); } },
    h('h2', {}, index >= 0 ? 'Kişiyi düzenle' : 'Yeni kişi'),
    h('label', { for: 'c-name' }, 'Ad (sesle söyleyeceğiniz şekilde)'), name,
    h('label', { for: 'c-aliases' }, 'Diğer söyleyişler (virgülle)'), aliases,
    h('label', { for: 'c-phone' }, 'Telefon'), phone,
    h('label', { for: 'c-email' }, 'E-posta'), email,
    h('div', { class: 'row' },
      h('button', { class: 'btn primary', type: 'submit' }, 'Kaydet'),
      h('button', { class: 'btn', type: 'button', onclick: () => { editing = null; renderContacts(); } }, 'Vazgeç'),
      index >= 0 && h('button', {
        class: 'btn danger', type: 'button',
        onclick: () => {
          if (!window.confirm(`${c.name} silinsin mi?`)) return;
          S.contacts.splice(index, 1); persist(); editing = null; renderContacts();
        },
      }, 'Sil'),
    ),
  );
}

async function importVcf(file) {
  if (!file) return;
  const found = parseVCards(await file.text());
  const known = new Set(S.contacts.map((c) => c.name.toLocaleLowerCase('tr-TR')));
  let added = 0;
  for (const c of found) {
    const key = c.name.toLocaleLowerCase('tr-TR');
    if (known.has(key)) continue;
    known.add(key);
    S.contacts.push(c);
    added++;
  }
  S.contacts.sort((a, b) => a.name.localeCompare(b.name, 'tr'));
  persist();
  renderContacts();
  window.alert(found.length ? `${added} kişi eklendi (${found.length - added} tanesi zaten vardı).` : 'Dosyada kişi bulunamadı.');
}

function renderContacts() {
  const root = $('#contacts-body');
  root.replaceChildren();
  if (editing) {
    root.append(contactForm(editing.index >= 0 ? S.contacts[editing.index] : null, editing.index));
    return;
  }
  const file = h('input', { type: 'file', accept: '.vcf,text/vcard,text/x-vcard', hidden: true, onchange: (e) => importVcf(e.target.files[0]) });
  root.append(h('div', { class: 'card' },
    h('div', { class: 'row', style: 'margin-top:0' },
      h('button', { class: 'btn primary', type: 'button', onclick: () => { editing = { index: -1 }; renderContacts(); } }, '+ Kişi ekle'),
      h('button', { class: 'btn', type: 'button', onclick: () => file.click() }, 'Rehberden aktar (.vcf)'),
      file,
    ),
    h('p', { class: 'hint', style: 'margin-top:10px' },
      'Tüm rehberi aktarmak için: iPhone\'da Kişiler → Listeler → “Tüm Kişiler”e basılı tutun → Dışa Aktar → Dosyalar\'a kaydedin, sonra buradan seçin. '
      + 'Apple, web uygulamalarının rehbere doğrudan erişmesine izin vermez. Kişiler yalnızca bu telefonda saklanır.'),
  ));
  if (!S.contacts.length) {
    root.append(h('div', { class: 'card' }, h('p', {}, 'Henüz kişi yok. Arayacağınız ve mesaj atacağınız kişileri ekleyin.')));
    return;
  }
  if (S.contacts.length > 8) {
    root.append(h('input', {
      type: 'search', placeholder: 'Kişi ara', value: contactFilter, 'aria-label': 'Kişi ara', style: 'margin-bottom:12px',
      oninput: (e) => { contactFilter = e.target.value; drawList(); },
    }));
  }
  const list = h('ul', { class: 'list card' });
  root.append(list);
  function drawList() {
    const f = contactFilter.trim().toLocaleLowerCase('tr-TR');
    list.replaceChildren(...S.contacts.map((c, i) => ({ c, i }))
      .filter(({ c }) => !f || c.name.toLocaleLowerCase('tr-TR').includes(f))
      .map(({ c, i }) => h('li', {},
        h('div', { class: 'grow' },
          h('div', { class: 'name' }, c.name),
          h('div', { class: 'sub' }, [c.phone, c.email, (c.aliases || []).join(', ')].filter(Boolean).join(' · ')),
        ),
        h('button', { class: 'btn small', type: 'button', onclick: () => { editing = { index: i }; renderContacts(); } }, 'Düzenle'),
      )));
  }
  drawList();
}

// ---- ses eğitimi ---------------------------------------------------------------

let trainHeard = '';
let trainListening = false;

function trainingPreview(sentence, heard) {
  const copy = JSON.parse(JSON.stringify(S.profile));
  return learn(copy, sentence, heard);
}

function renderTraining() {
  const root = $('#training-body');
  root.replaceChildren();
  const total = TRAINING_SENTENCES.length;
  const idx = S.trainingIndex % total;
  const sentence = TRAINING_SENTENCES[idx];
  const sum = profileSummary(S.profile);

  root.append(h('div', { class: 'card' },
    h('p', {}, 'Aşağıdaki cümleyi kendi doğal konuşmanızla okuyun. Asistan, sizi dinleyen sistemin hangi sesleri karıştırdığını öğrenir '
      + 've komutlarınızı, kişi adlarını buna göre eşleştirir.'),
    h('div', { class: 'progress' }, h('i', { style: `width:${Math.round((Math.min(S.trainingIndex, total) / total) * 100)}%` })),
    h('p', { class: 'hint' }, S.trainingIndex >= total
      ? `Eğitim tamamlandı (${sum.samples} cümle). İsterseniz devam edip pekiştirebilirsiniz.`
      : `${Math.min(S.trainingIndex, total)} / ${total} cümle okundu`),
  ));

  const card = h('div', { class: 'card' },
    h('p', { class: 'hint' }, `Cümle ${idx + 1}`),
    h('p', { class: 'sentence' }, sentence),
  );
  if (trainHeard) {
    const res = trainingPreview(sentence, trainHeard);
    card.append(
      h('p', { class: 'hint' }, 'Duyulan:'),
      h('p', { class: 'heard' }, res.pairs.map((p) => h('span', { class: p.ok ? 'ok' : 'bad' }, (p.heard || '—') + ' '))),
      h('p', { class: 'hint' }, `Doğru anlaşılan kelime: %${Math.round(res.similarity * 100)}. `
        + (res.similarity === 1 ? 'Harika!' : 'Sorun değil: kırmızı kelimelerden öğreneceğim.')),
      h('div', { class: 'row' },
        h('button', {
          class: 'btn primary', type: 'button',
          onclick: () => { learn(S.profile, sentence, trainHeard); S.trainingIndex += 1; trainHeard = ''; persist(); renderTraining(); },
        }, 'Kaydet ve devam et'),
        h('button', { class: 'btn', type: 'button', onclick: () => { trainHeard = ''; renderTraining(); } }, 'Tekrar oku'),
      ),
    );
  } else {
    const typed = h('input', { type: 'text', placeholder: 'Ya da klavye mikrofonuyla buraya dikte edin', 'aria-label': 'Dikte alanı' });
    card.append(
      h('button', {
        class: 'btn primary block', type: 'button', disabled: trainListening,
        onclick: async () => {
          unlockSpeech();
          trainListening = true;
          renderTraining();
          let alts = null;
          try {
            alts = await listenOnce({ silenceMs: 2200 }).promise;
          } catch (err) {
            window.alert(err.code === 'unsupported'
              ? 'Bu tarayıcıda ses tanıma yok. Alttaki kutuya klavye mikrofonuyla dikte edebilirsiniz.'
              : 'Mikrofon başlatılamadı. İzinleri kontrol edin ya da alttaki kutuya dikte edin.');
          }
          trainListening = false;
          if (alts) trainHeard = alts[0];
          renderTraining();
        },
      }, trainListening ? 'Dinliyorum… cümleyi okuyun' : '🎤 Dokun ve cümleyi oku'),
      h('form', { class: 'typed', style: 'margin-top:10px', onsubmit: (e) => { e.preventDefault(); if (typed.value.trim()) { trainHeard = typed.value.trim(); renderTraining(); } } },
        typed, h('button', { type: 'submit', 'aria-label': 'Tamam' }, '➤')),
      h('div', { class: 'row' },
        h('button', { class: 'btn small', type: 'button', onclick: () => { S.trainingIndex += 1; persist(); renderTraining(); } }, 'Bu cümleyi atla'),
      ),
    );
  }
  root.append(card);

  if (sum.samples) {
    root.append(h('div', { class: 'card' },
      h('h2', {}, 'Öğrendiklerim'),
      h('p', {}, `${sum.samples} cümle okundu. Sistemin sizi doğru anlama oranı: %${Math.round((sum.accuracy || 0) * 100)}.`),
      sum.sounds.length ? h('p', {}, 'Karışan sesler: ', sum.sounds.map((s) => h('span', { class: 'pill' }, `“${s.meant}” → “${s.heard}” duyuluyor (${s.n})`))) : null,
      sum.words.length ? h('p', {}, 'Karışan kelimeler: ', sum.words.map((w) => h('span', { class: 'pill' }, `${w.meant} → ${w.heard}`))) : null,
      h('div', { class: 'row' },
        h('button', {
          class: 'btn danger small', type: 'button',
          onclick: () => {
            if (!window.confirm('Ses eğitimi sıfırlansın mı?')) return;
            S.profile = emptyProfile(); S.trainingIndex = 0; trainHeard = ''; persist(); renderTraining();
          },
        }, 'Eğitimi sıfırla'),
      ),
    ));
  }
}

// ---- ayarlar -------------------------------------------------------------------

function toggle(key, title, desc) {
  return h('label', { class: 'toggle' },
    h('span', {}, title, h('small', {}, desc)),
    h('input', {
      type: 'checkbox', checked: S.settings[key],
      onchange: (e) => { S.settings[key] = e.target.checked; persist(); },
    }),
  );
}

function renderSettings() {
  const root = $('#settings-body');
  root.replaceChildren();

  const cc = h('input', {
    id: 's-cc', type: 'text', inputmode: 'numeric', value: S.settings.countryCode,
    onchange: (e) => { S.settings.countryCode = e.target.value.replace(/\D/g, '') || '90'; persist(); },
  });
  const sms = h('input', {
    id: 's-sms', type: 'text', value: S.settings.smsShortcut, placeholder: 'Boş bırakın (önerilen)',
    onchange: (e) => { S.settings.smsShortcut = e.target.value.trim(); persist(); },
  });
  root.append(h('div', { class: 'card' },
    h('h2', {}, 'Tercihler'),
    toggle('tts', 'Sesli yanıt', 'Asistan yanıtlarını sesli okur.'),
    toggle('handsFree', 'Eller serbest', 'Her yanıttan sonra yeniden dinler. Uygulama açık ve ekranda olmalıdır.'),
    toggle('confirmAlways', 'Her zaman onay sor', 'Arama ve mesajdan önce “emin misiniz” diye sorar.'),
    h('label', { for: 's-wake' }, 'Uyandırma kelimesi'),
    h('input', {
      id: 's-wake', type: 'text', value: S.settings.wakeWord || 'Loki', placeholder: 'Loki',
      onchange: (e) => { S.settings.wakeWord = e.target.value.trim() || 'Loki'; persist(); updateWakeUI(); },
    }),
    h('p', { class: 'hint', style: 'margin-top:4px' }, 'Asistan sekmesindeki “…ile çağır” düğmesini açınca, bu kelimeyi '
      + 'duyunca kendi kendine dinlemeye başlar. Yalnızca uygulama açık ve ekrandayken çalışır; iPhone, ekran kapalıyken '
      + 've uygulama arka plandayken mikrofonu kapatır.'),
    h('label', { for: 's-cc' }, 'Ülke kodu (WhatsApp için)'), cc,
    h('label', { for: 's-sms' }, 'Mesajı dokunmadan gönderen kestirmenin adı (gelişmiş)'), sms,
    h('p', { class: 'hint', style: 'margin-top:6px' }, 'Doldurursanız SMS\'ler Kestirmeler uygulamasındaki bu kestirmeye '
      + '“numara + alt satırda mesaj” olarak iletilir. Kurulumu README dosyasında anlatılır.'),
  ));

  // Akıllı yanıtlar (Gemini)
  const gKey = h('input', {
    id: 'g-key', type: 'password', value: S.settings.geminiKey, placeholder: 'AI… ile başlayan anahtar', autocapitalize: 'off', autocomplete: 'off', spellcheck: 'false',
    onchange: (e) => { S.settings.geminiKey = e.target.value.trim(); S.settings.geminiModel = ''; persist(); },
  });
  root.append(h('div', { class: 'card' },
    h('h2', {}, 'Akıllı yanıtlar (Gemini)'),
    h('p', { class: 'hint' }, 'Açarsanız asistan, komut olmayan her soruya Google Gemini ile konuşarak cevap verir (Jarvis gibi). '
      + 'Arama, mesaj, uygulama açma gibi komutlar yine telefonda, internetsiz çalışır.'),
    toggle('ai', 'Akıllı yanıtları aç', 'Komut olmayan sorular Gemini\'ye sorulur.'),
    h('label', { for: 'g-key' }, 'Ücretsiz Gemini API anahtarınız'), gKey,
    h('div', { class: 'row', style: 'margin-top:8px' },
      h('a', { class: 'btn small', href: 'https://aistudio.google.com/apikey', target: '_blank', rel: 'noopener' }, 'Ücretsiz anahtar al'),
      S.settings.geminiModel ? h('span', { class: 'pill' }, 'Model: ' + S.settings.geminiModel) : null,
    ),
    h('p', { class: 'hint', style: 'margin-top:10px' }, 'Anahtar yalnızca bu telefonda saklanır. Soru sorduğunuzda metniniz '
      + 'doğrudan Google\'a gider; kişileriniz ve komutlarınız gönderilmez. Google ücretsiz kullanımda bir günlük sınır koyar.'),
  ));

  // Uygulamalar
  const aName = h('input', { id: 'a-name', type: 'text', placeholder: 'Örn. Trendyol' });
  const aAlias = h('input', { id: 'a-alias', type: 'text', placeholder: 'Örn. trendyol uygulaması' });
  const aUrl = h('input', { id: 'a-url', type: 'url', placeholder: 'Örn. trendyol:// ya da https://…', autocapitalize: 'off' });
  root.append(h('div', { class: 'card' },
    h('h2', {}, 'Uygulamalar'),
    h('p', { class: 'hint' }, `Hazır tanınan ${APPS.length} uygulama: ${APPS.map((a) => a.name).join(', ')}.`),
    h('p', { class: 'hint' }, 'iPhone, yüklü uygulamaların listesini paylaşmaz. Listede olmayan bir uygulamayı, açılış adresiyle (URL şeması) buradan ekleyin. '
      + 'Adresini bilmiyorsanız Kestirmeler\'de “Uygulamayı Aç” içeren bir kestirme oluşturup aşağıdaki Özel Komutlar\'a ekleyin.'),
    S.customApps.length ? h('ul', { class: 'list' }, S.customApps.map((a, i) => h('li', {},
      h('div', { class: 'grow' }, h('div', { class: 'name' }, a.name), h('div', { class: 'sub' }, a.url)),
      h('button', { class: 'btn danger small', type: 'button', onclick: () => { S.customApps.splice(i, 1); persist(); renderSettings(); } }, 'Sil'),
    ))) : null,
    h('form', {
      onsubmit: (e) => {
        e.preventDefault();
        const name = aName.value.trim(), url = aUrl.value.trim();
        if (!name || !/^[a-z][a-z0-9+.-]*:/i.test(url)) { window.alert('Ad ve geçerli bir adres (ör. uygulama://) gerekli.'); return; }
        if (/^(javascript|data|vbscript):/i.test(url)) { window.alert('Bu adres türü kullanılamaz.'); return; }
        S.customApps.push({ id: 'c' + Date.now(), name, aliases: aAlias.value.split(',').map((s) => s.trim()).filter(Boolean), url });
        persist(); renderSettings();
      },
    },
      h('label', { for: 'a-name' }, 'Uygulama adı'), aName,
      h('label', { for: 'a-alias' }, 'Diğer söyleyişler (virgülle)'), aAlias,
      h('label', { for: 'a-url' }, 'Açılış adresi'), aUrl,
      h('div', { class: 'row' }, h('button', { class: 'btn', type: 'submit' }, 'Uygulama ekle')),
    ),
  ));

  // Özel komutlar
  const kPhrase = h('input', { id: 'k-phrase', type: 'text', placeholder: 'Örn. ışıkları kapat' });
  const kType = h('select', { id: 'k-type' },
    h('option', { value: 'shortcut' }, 'Kestirme çalıştır'),
    h('option', { value: 'url' }, 'Adres aç'));
  const kTarget = h('input', { id: 'k-target', type: 'text', placeholder: 'Kestirmenin tam adı ya da adres', autocapitalize: 'off' });
  root.append(h('div', { class: 'card' },
    h('h2', {}, 'Özel komutlar'),
    h('p', { class: 'hint' }, 'Kendi cümlenizi bir Kestirme\'ye bağlayın. Kestirmeler uygulaması alarm kurma, ışık açma, müzik çalma gibi '
      + 'pek çok işi yapabilir; böylece asistan onları da sesle tetikler. Cümlenin devamı kestirmeye metin olarak iletilir.'),
    S.commands.length ? h('ul', { class: 'list' }, S.commands.map((c, i) => h('li', {},
      h('div', { class: 'grow' },
        h('div', { class: 'name' }, `“${c.phrase}”`),
        h('div', { class: 'sub' }, (c.type === 'shortcut' ? 'Kestirme: ' : 'Adres: ') + c.target)),
      h('button', { class: 'btn danger small', type: 'button', onclick: () => { S.commands.splice(i, 1); persist(); renderSettings(); } }, 'Sil'),
    ))) : null,
    h('form', {
      onsubmit: (e) => {
        e.preventDefault();
        const phrase = kPhrase.value.trim(), target = kTarget.value.trim();
        if (!phrase || !target) { window.alert('Cümle ve hedef gerekli.'); return; }
        if (kType.value === 'url' && (!/^[a-z][a-z0-9+.-]*:/i.test(target) || /^(javascript|data|vbscript):/i.test(target))) {
          window.alert('Geçerli bir adres girin (ör. https://… ya da uygulama://).'); return;
        }
        S.commands.push({ phrase, type: kType.value, target });
        persist(); renderSettings();
      },
    },
      h('label', { for: 'k-phrase' }, 'Söyleyeceğiniz cümle'), kPhrase,
      h('label', { for: 'k-type' }, 'Ne yapsın?'), kType,
      h('label', { for: 'k-target' }, 'Hedef'), kTarget,
      h('div', { class: 'row' }, h('button', { class: 'btn', type: 'submit' }, 'Komut ekle')),
    ),
  ));

  // Veriler
  const importFile = h('input', {
    type: 'file', accept: 'application/json,.json', hidden: true,
    onchange: async (e) => {
      try {
        const data = JSON.parse(await e.target.files[0].text());
        if (!data || !Array.isArray(data.contacts)) throw new Error('biçim');
        const base = defaultState();
        S = { ...base, ...data, settings: { ...base.settings, ...(data.settings || {}) }, profile: { ...base.profile, ...(data.profile || {}) } };
        persist(); renderSettings();
        window.alert('Yedek geri yüklendi.');
      } catch {
        window.alert('Bu dosya okunamadı.');
      }
    },
  });
  root.append(h('div', { class: 'card' },
    h('h2', {}, 'Verileriniz'),
    h('p', { class: 'hint' }, 'Kişiler, ses eğitimi ve ayarlar yalnızca bu telefonda durur; hiçbir sunucuya gönderilmez. '
      + 'Safari verilerini silerseniz kaybolur, bu yüzden ara sıra yedek alın.'),
    h('div', { class: 'row' },
      h('button', {
        class: 'btn', type: 'button',
        onclick: () => {
          const blob = new Blob([JSON.stringify(S, null, 2)], { type: 'application/json' });
          const a = h('a', { href: URL.createObjectURL(blob), download: 'sesli-asistan-yedek.json' });
          document.body.append(a); a.click(); a.remove();
          setTimeout(() => URL.revokeObjectURL(a.href), 5000);
        },
      }, 'Yedek al'),
      h('button', { class: 'btn', type: 'button', onclick: () => importFile.click() }, 'Yedeği geri yükle'), importFile,
      h('button', {
        class: 'btn danger', type: 'button',
        onclick: () => {
          if (!window.confirm('Tüm kişiler, eğitim ve ayarlar silinsin mi?')) return;
          S = defaultState(); persist(); renderSettings();
        },
      }, 'Her şeyi sil'),
    ),
  ));
}

// ---- başlangıç -----------------------------------------------------------------

renderWelcome();
setMode('idle');

document.addEventListener('visibilitychange', () => {
  if (document.visibilityState !== 'visible') {
    // iPhone arka planda mikrofonu zaten keser; biz de temiz durduralım.
    stopListening(); stopSpeaking(); pauseWake();
  } else {
    keepAwake();
    if (wakeOn) resumeWake();
  }
});

if ('serviceWorker' in navigator && /^https?:$/.test(location.protocol)) {
  navigator.serviceWorker.register('sw.js').catch(() => { /* çevrimdışı destek isteğe bağlı */ });
}
