// Türkçe metin yardımcıları: küçük harfe çevirme, aksan katlama, kelimelere ayırma.

const FOLD = { 'ç': 'c', 'ğ': 'g', 'ı': 'i', 'ö': 'o', 'ş': 's', 'ü': 'u', 'â': 'a', 'î': 'i', 'û': 'u' };

export function lower(s) {
  return String(s).normalize('NFC').toLocaleLowerCase('tr-TR').replace(/̇/g, '');
}

/** Küçük harf + Türkçe karakterleri ASCII karşılığına indirger (eşleştirme için). */
export function fold(s) {
  return lower(s).replace(/[çğıöşüâîû]/g, (c) => FOLD[c]);
}

const APOS = /[’‘`´]/g;

/**
 * Metni kelimelere ayırır. Her kelime için:
 *  raw   : özgün yazım (mesaj gövdesi için)
 *  clean : küçük harf, noktalama yok, Türkçe karakterler korunur
 *  key   : katlanmış, kesme işareti yok (eşleştirme anahtarı)
 *  stem  : kesme işaretinden önceki kısım (katlanmış)  "ahmet'e" -> "ahmet"
 *  suffix: kesme işaretinden sonraki kısım (katlanmış) "ahmet'e" -> "e"
 */
export function tokenize(text) {
  const out = [];
  for (const part of String(text || '').split(/\s+/)) {
    if (!part) continue;
    const raw = part.replace(APOS, "'");
    const clean = lower(raw).replace(/[^\p{L}\p{N}'+]/gu, '').replace(/^'+|'+$/g, '');
    if (!clean) continue;
    const folded = fold(clean);
    const i = folded.indexOf("'");
    out.push({
      raw: raw.replace(/^[^\p{L}\p{N}+]+|[^\p{L}\p{N}]+$/gu, ''),
      clean: clean.replace(/'/g, ''),
      key: folded.replace(/'/g, ''),
      stem: i >= 0 ? folded.slice(0, i) : folded,
      suffix: i >= 0 ? folded.slice(i + 1).replace(/'/g, '') : '',
    });
  }
  return out;
}

export function capitalize(s) {
  s = String(s || '').trim();
  return s ? s.charAt(0).toLocaleUpperCase('tr-TR') + s.slice(1) : s;
}
