// Türkçe sesli komut çözümleyici.
// parse(metin, bağlam) -> { intent, ... }   (bağlam: kişiler, uygulamalar, özel komutlar, ses profili)

import { tokenize, fold, capitalize } from './text.js';
import { distance, maxDist, kwMaxDist } from './fuzzy.js';

const WORDS = {
  filler: ['lutfen', 'hey', 'asistan', 'bana', 'hemen', 'simdi', 'sesli'],
  question: ['misin', 'musun', 'misiniz', 'musunuz', 'mi', 'mu', 'lutfen'],
  call: ['ara', 'arar', 'arasana', 'arayin', 'arayalim'],
  callNoise: ['telefon', 'telefonla', 'telefonu', 'telefonunu', 'numarayi', 'numarasini', 'numara', 'cep', 'sesli', 'hatti'],
  video: ['goruntulu', 'facetime', 'feystaym'],
  msgNoun: ['mesaj', 'mesaji', 'mesajini', 'sms', 'ileti'],
  msgVerb: ['yaz', 'yazar', 'gonder', 'gonderir', 'yolla', 'yollar', 'soyle', 'soyler', 'ilet', 'iletir'],
  msgNoise: ['mesaj', 'mesaji', 'mesajini', 'sms', 'ileti', 'yaz', 'yazar', 'gonder', 'gonderir', 'yolla', 'yollar',
    'soyle', 'soyler', 'ilet', 'iletir', 'at', 'atar', 'diye', 'uzerinden', 'ile', 'bir', 'ki', 'sunu', 'soyle'],
  mailNoun: ['eposta', 'epostasi', 'mail', 'maili', 'email', 'posta'],
  open: ['ac', 'acar', 'baslat', 'calistir'],
  openNoise: ['uygulamasini', 'uygulamasi', 'uygulamayi', 'uygulama', 'programini', 'programi', 'adli', 'isimli'],
  shortcut: ['kestirme', 'kestirmesi', 'kestirmesini', 'kestirmeyi'],
  searchVerb: ['ara', 'arar', 'arat', 'bul', 'bulur', 'ac', 'acar', 'cal', 'calar', 'izle', 'oynat', 'goster', 'dinle', 'dinlet'],
  wh: ['nedir', 'kimdir', 'nerede', 'neresi', 'nasil', 'neden', 'nicin', 'kac', 'hangi', 'kim', 'hava'],
  yes: ['evet', 'tamam', 'olur', 'onayla', 'onayliyorum', 'dogru', 'gonder', 'ara', 'yap', 'aynen', 'he', 'peki', 'tabii', 'tabi'],
  no: ['hayir', 'iptal', 'vazgec', 'yok', 'yanlis', 'istemiyorum', 'dur', 'bosver', 'olmaz', 'gonderme', 'arama'],
  cancel: ['iptal', 'vazgec', 'bosver', 'dur', 'sus', 'kapat'],
};

const CHANNELS = [
  { id: 'whatsapp', names: ['whatsapp', 'vatsap', 'watsap', 'whatsap', 'vatsapp'] },
  { id: 'telegram', names: ['telegram'] },
];

const PLATFORMS = [
  { id: 'youtube', names: ['youtube', 'yutup', 'yutub'] },
  { id: 'google', names: ['google', 'gugil', 'internet', 'web', 'safari'] },
  { id: 'spotify', names: ['spotify', 'spotifay'] },
  { id: 'maps', names: ['harita', 'haritalar', 'maps'] },
  { id: 'appstore', names: ['appstore', 'apstor'] },
  { id: 'wikipedia', names: ['wikipedia', 'vikipedi'] },
];

const LOCATIVE = ['da', 'de', 'ta', 'te', 'dan', 'den', 'tan', 'ten'];
const NAME_SUFFIXES = [
  'yi', 'yu', 'i', 'u', 'ye', 'ya', 'e', 'a', 'nin', 'nun', 'in', 'un', 'yle', 'yla', 'le', 'la',
  'den', 'dan', 'ten', 'tan', 'de', 'da', 'te', 'ta', 'mi', 'mu', 'me', 'ma', 'm', 'ni', 'nu', 'ne', 'na',
  'si', 'su', 'sini', 'sunu', 'sine', 'suna',
];

function inList(tok, list, profile) {
  if (!tok) return false;
  for (const form of tok.suffix ? [tok.key, tok.stem] : [tok.key]) {
    if (list.includes(form)) return true;
  }
  for (const w of list) {
    if (w.length < 3 || Math.abs(w.length - tok.key.length) > 2) continue;
    if (distance(tok.key, w, profile) <= kwMaxDist(w.length)) return true;
  }
  return false;
}

function hasWord(toks, list, profile) {
  return toks.some((t) => inList(t, list, profile));
}

/** Bir kelimenin olası kök biçimleri: tam hali, kesme öncesi, bilinen ekler atılmış halleri. */
function variants(tok) {
  const set = new Set([tok.key]);
  if (tok.suffix) set.add(tok.stem);
  else {
    for (const s of NAME_SUFFIXES) {
      if (tok.key.length - s.length >= 2 && tok.key.endsWith(s)) set.add(tok.key.slice(0, -s.length));
    }
  }
  return [...set];
}

/**
 * Kelime dizisi içinde en iyi eşleşen varlığı (kişi / uygulama) bulur.
 * entities: [{ ref, names: [metin, ...] }]
 * Dönen: { ref, dist, exact, start, end, ambiguous: [ref...] } veya null
 */
export function findEntity(toks, entities, profile, opts = {}) {
  const hits = [];
  for (const ent of entities) {
    let best = null;
    for (const name of ent.names) {
      const words = tokenize(name).map((t) => t.key);
      if (!words.length) continue;
      const target = words.join('');
      const limit = maxDist(target.length);
      const sizes = new Set([words.length, words.length + 1]);
      if (words.length > 1) sizes.add(words.length - 1);
      for (const size of sizes) {
        if (size < 1 || size > toks.length) continue;
        for (let i = 0; i + size <= toks.length; i++) {
          if (opts.full && (i !== 0 || size !== toks.length)) continue;
          const head = toks.slice(i, i + size - 1).map((t) => t.key).join('');
          for (const v of variants(toks[i + size - 1])) {
            const cand = head + v;
            if (Math.abs(cand.length - target.length) > limit) continue;
            const d = distance(cand, target, profile);
            if (d > limit) continue;
            // Ek atılarak bulunan eşleşmeye çok küçük bir ceza: tam yazım önce gelsin.
            const score = d + (size !== words.length ? 0.05 : 0);
            if (!best || score < best.score || (score === best.score && size > best.size)) {
              best = { ref: ent.ref, dist: d, score, size, start: i, end: i + size };
            }
          }
        }
      }
    }
    if (best) hits.push(best);
  }
  if (!hits.length) return null;
  hits.sort((a, b) => a.score - b.score || b.size - a.size || a.start - b.start);
  const top = hits[0];
  const ties = hits.filter((h) => h.score === top.score && h.size === top.size).map((h) => h.ref);
  return {
    ref: top.ref, dist: top.dist, exact: top.dist === 0, start: top.start, end: top.end,
    ambiguous: ties.length > 1 ? ties : null,
  };
}

function contactEntities(contacts) {
  return (contacts || []).map((c) => {
    const names = [c.name, ...(c.aliases || [])].filter(Boolean);
    const first = tokenize(c.name)[0];
    if (first && tokenize(c.name).length > 1) names.push(first.clean);
    return { ref: c, names };
  });
}

function appEntities(apps) {
  return (apps || []).map((a) => ({ ref: a, names: [a.name, ...(a.aliases || [])] }));
}

function rawText(toks) {
  return toks.map((t) => t.raw).join(' ').trim();
}

/** Son kelimedeki kesmeli eki atar: "Tarkan'ı" -> "Tarkan". */
function rawQuery(toks) {
  if (!toks.length) return '';
  const parts = toks.map((t) => t.raw);
  const last = parts[parts.length - 1];
  const i = last.indexOf("'");
  if (i > 0) parts[parts.length - 1] = last.slice(0, i);
  return parts.join(' ').trim();
}

function stripEdges(toks, list, profile) {
  let a = 0, b = toks.length;
  while (a < b && inList(toks[a], list, profile)) a++;
  while (b > a && inList(toks[b - 1], list, profile)) b--;
  return toks.slice(a, b);
}

function findChannel(toks, profile) {
  for (let i = 0; i < toks.length; i++) {
    for (const ch of CHANNELS) {
      for (const size of [1, 2]) {
        if (i + size > toks.length) continue;
        const last = toks[i + size - 1];
        const head = toks.slice(i, i + size - 1).map((t) => t.key).join('');
        for (const v of variants(last)) {
          const cand = head + v;
          if (ch.names.some((n) => distance(cand, n, profile) <= maxDist(n.length) - 0.5)) {
            return { id: ch.id, start: i, end: i + size };
          }
        }
      }
    }
  }
  return null;
}

function without(toks, start, end) {
  return toks.slice(0, start).concat(toks.slice(end));
}

// ---- niyet çözücüler -------------------------------------------------------

function parseCustom(toks, ctx) {
  let best = null;
  for (const cmd of ctx.commands || []) {
    const words = tokenize(cmd.phrase).map((t) => t.key);
    if (!words.length) continue;
    const target = words.join('');
    for (const size of [words.length, words.length + 1, words.length - 1]) {
      if (size < 1 || size > toks.length) continue;
      const cand = toks.slice(0, size).map((t) => t.key).join('');
      const d = distance(cand, target, ctx.profile);
      if (d <= maxDist(target.length) && (!best || d < best.d)) best = { cmd, d, size };
    }
  }
  if (!best) return null;
  return { intent: 'custom', command: best.cmd, input: rawText(toks.slice(best.size)), exact: best.d === 0 };
}

function parseLocal(toks, p) {
  const keys = toks.map((t) => t.key);
  const has = (w) => keys.includes(w);
  if (has('saat') && has('kac')) return { intent: 'time' };
  if ((has('bugun') && (has('gunlerden') || has('tarih') || has('ayin'))) || (keys.length === 1 && has('tarih'))) {
    return { intent: 'date' };
  }
  if (has('yardim') || has('komutlar') || (has('ne') && (has('yapabilirsin') || has('yapabiliyorsun')))) {
    return { intent: 'help' };
  }
  if (keys.length === 1 && WORDS.cancel.includes(keys[0])) return { intent: 'cancel' };
  if (has('tekrarla') || (has('tekrar') && (has('et') || has('soyle')))) return { intent: 'repeat' };
  return null;
}

function parseDirections(toks, p) {
  const keys = toks.map((t) => t.key);
  let cut = -1;
  for (let i = 0; i < keys.length; i++) {
    if (keys[i] === 'yol' && (keys[i + 1] || '').startsWith('tarif')) { cut = i; break; }
    if (keys[i] === 'nasil' && (keys[i + 1] || '').startsWith('gid')) { cut = i; break; }
    if (keys[i].startsWith('navigasyon')) { cut = i; break; }
  }
  if (cut < 0) return null;
  const dest = stripEdges(toks.slice(0, cut), ['icin', 'bana', 'beni', 'buradan'], p);
  return { intent: 'directions', destination: rawQuery(dest) };
}

function parsePlatformSearch(toks, p) {
  if (toks.length < 2) return null;
  const last = toks[toks.length - 1];
  if (!inList(last, WORDS.searchVerb, p)) return null;
  for (let i = 0; i < toks.length - 1; i++) {
    for (const size of [2, 1]) {
      if (i + size > toks.length - 1) continue;
      const lastTok = toks[i + size - 1];
      const head = toks.slice(i, i + size - 1).map((t) => t.key).join('');
      let stem = null;
      if (lastTok.suffix && LOCATIVE.includes(lastTok.suffix)) stem = lastTok.stem;
      else if (!lastTok.suffix) {
        const s = LOCATIVE.find((x) => lastTok.key.endsWith(x) && lastTok.key.length - x.length >= 3);
        if (s) stem = lastTok.key.slice(0, -s.length);
      }
      if (stem === null) continue;
      const cand = head + stem;
      for (const pl of PLATFORMS) {
        if (!pl.names.some((n) => distance(cand, n, p) <= maxDist(n.length) - 0.5)) continue;
        const rest = without(toks.slice(0, -1), i, i + size);
        return { intent: 'search', platform: pl.id, query: rawQuery(rest) };
      }
    }
  }
  return null;
}

function resolveContact(toks, ctx) {
  const hit = findEntity(toks, contactEntities(ctx.contacts), ctx.profile);
  if (!hit) return { contact: null, rest: toks };
  return {
    contact: hit.ambiguous ? null : hit.ref,
    ambiguous: hit.ambiguous,
    exact: hit.exact,
    rest: without(toks, hit.start, hit.end),
  };
}

function parseMessage(toks, ctx) {
  const p = ctx.profile;
  const last = toks[toks.length - 1];
  const channel = findChannel(toks, p);
  const hasNoun = hasWord(toks, WORDS.msgNoun, p);
  const mail = hasWord(toks, WORDS.mailNoun, p);
  const endsVerb = inList(last, WORDS.msgVerb, p);
  if (!hasNoun && !mail && !channel && !endsVerb) return null;
  // "WhatsApp'tan Ahmet'i ara" bir arama komutudur, mesaj değil.
  if (!hasNoun && !mail && inList(last, WORDS.call, p) && !endsVerb) return null;

  let rest = channel ? without(toks, channel.start, channel.end) : toks;
  const who = resolveContact(rest, ctx);
  rest = who.rest;
  const noise = mail ? WORDS.msgNoise.concat(WORDS.mailNoun) : WORDS.msgNoise;
  const body = capitalize(rawText(stripEdges(rest, noise, p)));
  return {
    intent: mail ? 'email' : 'message',
    channel: channel ? channel.id : 'sms',
    contact: who.contact,
    ambiguous: who.ambiguous || null,
    exact: !!who.exact,
    body,
  };
}

function parseCall(toks, ctx) {
  const p = ctx.profile;
  const last = toks[toks.length - 1];
  const keys = toks.map((t) => t.key);
  const phoneVerb = keys.length >= 2 && keys[keys.length - 2] === 'telefon' && ['et', 'ac', 'eder'].includes(last.key);
  if (!inList(last, WORDS.call, p) && !phoneVerb) return null;
  let rest = toks.slice(0, phoneVerb ? -2 : -1);
  const video = hasWord(rest, WORDS.video, p);
  const channel = findChannel(rest, p);
  if (channel) rest = without(rest, channel.start, channel.end);
  rest = rest.filter((t) => !inList(t, WORDS.video, p) && !WORDS.callNoise.includes(t.key));
  const base = { intent: 'call', video, channel: channel ? channel.id : 'phone' };
  if (!rest.length) return { ...base, contact: null, query: '' };

  const digits = rest.map((t) => t.raw).join('').replace(/[^\d+]/g, '');
  if (digits.replace(/\D/g, '').length >= 3 && /^[\d+\s()-]+$/.test(rest.map((t) => t.raw).join(' '))) {
    return { ...base, number: digits, exact: true };
  }
  const who = resolveContact(rest, ctx);
  return {
    ...base,
    contact: who.contact,
    ambiguous: who.ambiguous || null,
    exact: !!who.exact,
    query: who.contact || who.ambiguous ? '' : rawQuery(rest),
  };
}

function parseOpen(toks, ctx, strict) {
  const p = ctx.profile;
  let rest;
  if (inList(toks[toks.length - 1], WORDS.open, p)) rest = toks.slice(0, -1);
  else if (toks.length > 1 && WORDS.open.includes(toks[0].key)) rest = toks.slice(1);
  else return null;
  const isShortcut = hasWord(rest, WORDS.shortcut, p);
  rest = rest.filter((t) => !WORDS.openNoise.includes(t.key) && !inList(t, WORDS.shortcut, p));
  if (!rest.length) return null;
  if (isShortcut) return { intent: 'shortcut', name: rawQuery(rest), input: '' };
  const hit = findEntity(rest, appEntities(ctx.apps), p, { full: true });
  if (hit) return { intent: 'open', app: hit.ref, exact: hit.exact };
  if (strict) return null;
  return { intent: 'open', app: null, name: rawQuery(rest) };
}

function parseQuestion(toks, p, text) {
  if (toks.some((t) => WORDS.wh.includes(t.key))) {
    return { intent: 'search', platform: 'google', query: text.trim().replace(/[?.!]+$/, ''), ask: true };
  }
  return null;
}

export function parse(text, ctx = {}) {
  const p = ctx.profile;
  let toks = tokenize(text);
  while (toks.length > 1 && WORDS.filler.includes(toks[0].key)) toks = toks.slice(1);
  while (toks.length > 1 && WORDS.question.includes(toks[toks.length - 1].key)) toks = toks.slice(0, -1);
  if (!toks.length) return { intent: 'none' };

  return parseCustom(toks, ctx)
    || parseLocal(toks, p)
    || parseDirections(toks, p)
    || parsePlatformSearch(toks, p)
    || parseOpen(toks, ctx, true)
    || parseMessage(toks, ctx)
    || parseCall(toks, ctx)
    || parseOpen(toks, ctx, false)
    || parseQuestion(toks, p, text)
    || { intent: 'unknown', text: String(text).trim() };
}

/** Evet / hayır yanıtı mı? 'yes' | 'no' | null */
export function yesNo(text, profile) {
  const toks = tokenize(text);
  if (!toks.length || toks.length > 4) return null;
  if (toks.some((t) => inList(t, WORDS.no, profile))) return 'no';
  if (toks.some((t) => inList(t, WORDS.yes, profile))) return 'yes';
  return null;
}

/** Birden çok tanıma alternatifi arasından en anlamlı sonucu seçer. */
export function parseBest(alternatives, ctx) {
  let best = null, bestRank = -1;
  for (const alt of alternatives) {
    const r = parse(alt, ctx);
    let rank = r.intent === 'unknown' || r.intent === 'none' ? 0 : 2;
    if ((r.intent === 'call' || r.intent === 'message' || r.intent === 'email') && !r.contact && !r.number) rank = 1;
    if (r.intent === 'open' && !r.app) rank = 1;
    if (r.exact) rank += 1;
    if (rank > bestRank) { best = { ...r, heard: alt }; bestRank = rank; }
  }
  return best;
}

export { fold };

/**
 * "Loki" (ya da ayarlanan) uyandırma kelimesini duyulan metinde arar; peltek karışmalara toleranslıdır.
 * Dönen: { command } (kelimeden sonrası varsa) veya { command: '' } — bulunamazsa null.
 * "hey loki", "hi loki", "loki annemi ara" gibi biçimleri tanır.
 */
export function detectWake(text, profile, phrase = 'loki') {
  const toks = tokenize(text);
  if (!toks.length) return null;
  const target = fold(phrase);
  const greet = ['hey', 'hay', 'hi', 'hay', 'ey', 'he', 'ok', 'okey', 'okay'];
  const limit = Math.max(1.5, maxDist(target.length));
  const scan = Math.min(toks.length, 3);
  for (let i = 0; i < scan; i++) {
    // Baştaki selamlama kelimelerini atla (hey/hi), ama komutun içinde kaybolmasın.
    if (i < 2 && greet.includes(toks[i].key)) continue;
    for (const v of variants(toks[i])) {
      if (distance(v, target, profile) <= limit) {
        return { command: toks.slice(i + 1).map((t) => t.raw).join(' ').trim() };
      }
    }
  }
  return null;
}

/** Serbest bir yanıttan ("Ahmet", "Ahmet Kaya'ya") kişi bulur. */
export function findContact(text, contacts, profile) {
  const hit = findEntity(tokenize(text), contactEntities(contacts), profile);
  if (!hit) return { contact: null, ambiguous: null, exact: false };
  return { contact: hit.ambiguous ? null : hit.ref, ambiguous: hit.ambiguous, exact: hit.exact };
}
