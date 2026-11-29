// Ses profili: kullanıcının okuduğu bilinen cümlelerle tanıyıcının duyduğu metni
// karşılaştırır, hangi seslerin / kelimelerin nasıl yanlış anlaşıldığını öğrenir.

import { tokenize } from './text.js';
import { align, similarity, subCost } from './fuzzy.js';

export function emptyProfile() {
  return { v: 1, pairs: {}, words: {}, samples: 0, okWords: 0, totalWords: 0 };
}

function bump(obj, key) {
  obj[key] = (obj[key] || 0) + 1;
}

/**
 * Bir (beklenen, duyulan) çiftinden öğrenir. Profili yerinde günceller.
 * Dönen: { similarity: 0..1, pairs: [{expected, heard, ok}] }
 */
export function learn(profile, expectedText, heardText) {
  const exp = tokenize(expectedText);
  const heard = tokenize(heardText);
  const sub = (h, e) => 1 - similarity(h.key, e.key, profile);
  const { ops } = align(heard, exp, sub, () => 0.8, () => 0.8);

  let ok = 0;
  const pairs = [];
  for (const op of ops) {
    if (!op.b) continue; // fazladan duyulan kelime
    if (!op.a) { pairs.push({ expected: op.b.clean, heard: '', ok: false }); continue; }
    const h = op.a, e = op.b;
    if (h.key === e.key) { ok++; pairs.push({ expected: e.clean, heard: h.clean, ok: true }); continue; }
    pairs.push({ expected: e.clean, heard: h.clean, ok: false });
    if (similarity(h.key, e.key, profile) < 0.45) continue; // alakasız: öğrenme
    profile.words[h.key] = profile.words[h.key] || {};
    bump(profile.words[h.key], e.clean);
    const chars = align(
      [...h.key], [...e.key],
      (a, b) => subCost(a, b, profile), () => 1, () => 1,
    );
    for (const c of chars.ops) {
      if (c.a === c.b) continue;
      bump(profile.pairs, (c.a || '') + '>' + (c.b || ''));
    }
  }
  profile.samples += 1;
  profile.okWords += ok;
  profile.totalWords += exp.length;
  return { similarity: exp.length ? ok / exp.length : 1, pairs };
}

/**
 * Serbest metinde (mesaj gövdesi) en az iki kez aynı şekilde yanlış duyulmuş
 * kelimeleri, kullanıcının asıl kastettiği kelimeyle değiştirir.
 */
export function applyWordMap(text, profile) {
  if (!profile || !profile.words) return text;
  return String(text).split(/(\s+)/).map((part) => {
    const tok = tokenize(part)[0];
    if (!tok) return part;
    const m = profile.words[tok.key];
    if (!m) return part;
    let best = null, bestN = 0;
    for (const [w, n] of Object.entries(m)) if (n > bestN) { best = w; bestN = n; }
    if (bestN < 2) return part;
    const trail = (part.match(/[^\p{L}\p{N}]+$/u) || [''])[0];
    const isCap = part[0] !== part[0].toLocaleLowerCase('tr-TR');
    return (isCap ? best[0].toLocaleUpperCase('tr-TR') + best.slice(1) : best) + trail;
  }).join('');
}

/** Arayüzde göstermek için öğrenilenlerin özeti. */
export function profileSummary(profile) {
  const sounds = Object.entries(profile.pairs || {})
    .filter(([k]) => { const [a, b] = k.split('>'); return a && b; })
    .sort((x, y) => y[1] - x[1])
    .slice(0, 12)
    .map(([k, n]) => { const [heard, meant] = k.split('>'); return { heard, meant, n }; });
  const words = [];
  for (const [heard, m] of Object.entries(profile.words || {})) {
    for (const [meant, n] of Object.entries(m)) words.push({ heard, meant, n });
  }
  words.sort((x, y) => y.n - x.n);
  return {
    samples: profile.samples || 0,
    accuracy: profile.totalWords ? profile.okWords / profile.totalWords : null,
    sounds,
    words: words.slice(0, 20),
  };
}
