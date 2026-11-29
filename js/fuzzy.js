// Kişiye uyarlanabilen bulanık eşleştirme.
// Peltek konuşmada sık görülen ses karışmaları (s->t/f, z->d, r->l/y ...) varsayılan
// olarak "ucuz" sayılır; ses eğitiminde öğrenilen karışmalar daha da ucuzlar.

const PRIOR_PAIRS = [
  's-t', 's-f', 'z-d', 's-z', 'r-l', 'r-y', 'r-g', 'j-z', 'c-s', 'c-j',
  'g-k', 'b-p', 'd-t', 'c-t', 'j-s',
];
const PRIORS = new Set();
for (const p of PRIOR_PAIRS) {
  const [a, b] = p.split('-');
  PRIORS.add(a + '>' + b);
  PRIORS.add(b + '>' + a);
}

function learnedCost(n) {
  return n >= 3 ? 0.1 : 0.25;
}

/** Duyulan `h` harfinin aslında `t` olma maliyeti (0 = aynı, 1 = alakasız). */
export function subCost(h, t, profile) {
  if (h === t) return 0;
  const n = profile && profile.pairs && profile.pairs[h + '>' + t];
  if (n) return learnedCost(n);
  return PRIORS.has(h + '>' + t) ? 0.5 : 1;
}

function gapCost(key, profile) {
  return profile && profile.pairs && profile.pairs[key] ? 0.4 : 1;
}

/** Duyulan metin ile hedef arasındaki ağırlıklı düzenleme mesafesi. */
export function distance(heard, target, profile) {
  const n = heard.length, m = target.length;
  if (!n) return m;
  if (!m) return n;
  let prev = new Array(m + 1), cur = new Array(m + 1);
  prev[0] = 0;
  for (let j = 1; j <= m; j++) prev[j] = prev[j - 1] + gapCost('>' + target[j - 1], profile);
  for (let i = 1; i <= n; i++) {
    const h = heard[i - 1];
    cur[0] = prev[0] + gapCost(h + '>', profile);
    for (let j = 1; j <= m; j++) {
      const t = target[j - 1];
      cur[j] = Math.min(
        prev[j - 1] + subCost(h, t, profile),
        prev[j] + gapCost(h + '>', profile),
        cur[j - 1] + gapCost('>' + t, profile),
      );
    }
    [prev, cur] = [cur, prev];
  }
  return prev[m];
}

export function similarity(heard, target, profile) {
  const len = Math.max(heard.length, target.length);
  return len ? 1 - distance(heard, target, profile) / len : 1;
}

/** Hedef uzunluğuna göre kabul edilebilir en büyük mesafe (isimler / uygulamalar). */
export function maxDist(len) {
  if (len <= 3) return 0.5;
  if (len <= 5) return 1;
  if (len <= 8) return 1.5;
  return 2.5;
}

/** Komut kelimeleri için daha sıkı eşik: kısa kelimelerde yalnızca bilinen karışmalar. */
export function kwMaxDist(len) {
  if (len <= 3) return 0.5;
  if (len <= 5) return 0.75;
  if (len <= 8) return 1.5;
  return 2.5;
}

/**
 * Genel hizalama (geri izlemeli). a: duyulan, b: beklenen.
 * Dönen ops: [{a, b}] — a veya b boşluk (null) olabilir.
 */
export function align(a, b, sub, del, ins) {
  const n = a.length, m = b.length;
  const d = Array.from({ length: n + 1 }, () => new Array(m + 1).fill(0));
  for (let i = 1; i <= n; i++) d[i][0] = d[i - 1][0] + del(a[i - 1]);
  for (let j = 1; j <= m; j++) d[0][j] = d[0][j - 1] + ins(b[j - 1]);
  for (let i = 1; i <= n; i++) {
    for (let j = 1; j <= m; j++) {
      d[i][j] = Math.min(
        d[i - 1][j - 1] + sub(a[i - 1], b[j - 1]),
        d[i - 1][j] + del(a[i - 1]),
        d[i][j - 1] + ins(b[j - 1]),
      );
    }
  }
  const ops = [];
  let i = n, j = m;
  const eq = (x, y) => Math.abs(x - y) < 1e-9;
  while (i > 0 || j > 0) {
    if (i > 0 && j > 0 && eq(d[i][j], d[i - 1][j - 1] + sub(a[i - 1], b[j - 1]))) {
      ops.push({ a: a[i - 1], b: b[j - 1] }); i--; j--;
    } else if (i > 0 && eq(d[i][j], d[i - 1][j] + del(a[i - 1]))) {
      ops.push({ a: a[i - 1], b: null }); i--;
    } else {
      ops.push({ a: null, b: b[j - 1] }); j--;
    }
  }
  ops.reverse();
  return { cost: d[n][m], ops };
}
