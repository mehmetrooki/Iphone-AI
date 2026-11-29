// Uçtan uca duman testi: sahte bir ses tanıyıcıyla gerçek sayfayı sürer.
// Çalıştırma: node tests/e2e.mjs   (Playwright + Chromium gerekir)
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { extname, join, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';

// Playwright genel kurulu olabilir (NODE_PATH); ESM import bunu görmediği için require kullanılır.
const { chromium } = createRequire(import.meta.url)('playwright');

const ROOT = join(fileURLToPath(new URL('.', import.meta.url)), '..');
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.png': 'image/png', '.webmanifest': 'application/manifest+json' };

const server = createServer(async (req, res) => {
  try {
    let path = normalize(decodeURIComponent(new URL(req.url, 'http://x').pathname));
    if (path.endsWith('/')) path += 'index.html';
    const data = await readFile(join(ROOT, path));
    res.writeHead(200, { 'content-type': TYPES[extname(path)] || 'application/octet-stream' });
    res.end(data);
  } catch {
    res.writeHead(404); res.end('yok');
  }
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}/`;

const shot = process.argv[2]; // isteğe bağlı: ekran görüntüsü klasörü
const browser = await chromium.launch();
const context = await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: shot ? 2 : 1, locale: 'tr-TR' });
const page = await context.newPage();
const errors = [];
page.on('pageerror', (e) => errors.push(String(e)));
page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });

await page.addInitScript(() => {
  // Sahte tanıyıcı: sıradaki cümleyi "duyar".
  window.__say = [];
  window.__nav = [];
  window.__navHook = (url) => window.__nav.push(url);
  class FakeRecognition {
    start() {
      const text = window.__say.shift();
      setTimeout(() => {
        if (text) {
          const result = Object.assign([{ transcript: text }], { isFinal: true });
          this.onresult && this.onresult({ results: [result] });
        }
        setTimeout(() => this.onend && this.onend(), 10);
      }, 10);
    }
    stop() {}
  }
  window.SpeechRecognition = FakeRecognition;
  window.webkitSpeechRecognition = FakeRecognition;
  // Seslendirme testte anında bitsin.
  window.speechSynthesis.speak = (u) => setTimeout(() => u.onend && u.onend(), 0);
  window.prompt = () => window.__promptAnswer;
  // Sahte Gemini: her isteğe sabit yanıt döndürür, istekleri kaydeder.
  window.__gemini = [];
  const realFetch = window.fetch;
  window.fetch = async (url, opts) => {
    if (typeof url === 'string' && url.includes('generativelanguage.googleapis.com')) {
      window.__gemini.push({ url, body: opts && opts.body ? JSON.parse(opts.body) : null });
      return { ok: true, status: 200, json: async () => ({ candidates: [{ content: { parts: [{ text: 'İstanbul bugün parçalı bulutlu, on sekiz derece.' }] } }] }) };
    }
    return realFetch(url, opts);
  };
});

await page.goto(base);
const lastBot = () => page.locator('.bubble.bot').last().innerText();
const nav = () => page.evaluate(() => window.__nav);
// hear(cümle, ...sonraki yanıtlar): asistan soru sorarsa sıradaki yanıtı kendiliğinden "duyar".
const hear = async (...texts) => {
  const before = await page.locator('.bubble.bot').count();
  await page.evaluate((t) => window.__say.push(...t), texts);
  await page.click('#mic');
  await page.waitForFunction((n) => document.querySelectorAll('.bubble.bot').length > n && document.querySelector('#status').textContent === 'Hazır', before);
};

// 1) Kişi yokken arama: kişi eklemeye yönlendirir.
await hear('annemi ara');
assert.match(await lastBot(), /Henüz kayıtlı kişi yok/);
if (shot) await page.screenshot({ path: join(shot, '1-asistan.png') });

// 2) Kişi ekle.
const addContact = async (name, phone, aliases = '') => {
  await page.click('.tabs [data-view=contacts]');
  await page.click('text=+ Kişi ekle');
  await page.fill('#c-name', name);
  await page.fill('#c-aliases', aliases);
  await page.fill('#c-phone', phone);
  await page.click('text=Kaydet');
};
await addContact('Annem', '0532 111 22 33', 'anne');
await addContact('Ayşe', '0555 123 45 67');
await addContact('Sezer', '0533 000 00 00');
assert.equal(await page.locator('#contacts-body .list li').count(), 3);
if (shot) await page.screenshot({ path: join(shot, '2-kisiler.png') });
await page.click('.tabs [data-view=assistant]');

// 3) Tam eşleşme: doğrudan arar.
await hear('Annemi ara');
assert.match(await lastBot(), /Annem aranıyor/);
assert.equal((await nav()).at(-1), 'tel:+905321112233');

// 4) Mesaj: gövde eksik -> sorar -> yanıtı gövde olarak alır (soru sonrası kendiliğinden dinler).
await hear("Ayşe'ye mesaj gönder", 'Hayır bugün gelemiyorum');
await page.waitForFunction(() => window.__nav.length === 2);
assert.equal((await nav()).at(-1), 'sms:+905551234567&body=' + encodeURIComponent('Hayır bugün gelemiyorum'));

// 5) Peltek tanıma: "Tezel'i ala" -> Sezer, ama onay ister; "evet" ile arar.
await hear("Tezel'i ala", 'evet');
await page.waitForFunction(() => window.__nav.length === 3);
assert.equal((await nav()).at(-1), 'tel:+905330000000');
assert.match(await page.locator('.bubble.bot').nth(-2).innerText(), /Sezer aransın mı/);

// 6) WhatsApp mesajı ve uygulama açma, yazarak.
const type = async (text) => {
  const before = await page.locator('.bubble.bot').count();
  await page.fill('#typed-input', text);
  await page.press('#typed-input', 'Enter');
  await page.waitForFunction((n) => document.querySelectorAll('.bubble.bot').length > n && document.querySelector('#status').textContent === 'Hazır', before);
};
await type("WhatsApp'tan Ayşe'ye toplantı üçte yaz");
assert.equal((await nav()).at(-1), 'whatsapp://send?phone=905551234567&text=' + encodeURIComponent('Toplantı üçte'));
await type("Instagram'ı aç");
assert.equal((await nav()).at(-1), 'instagram://');
await type("YouTube'da kedi videoları ara");
assert.equal((await nav()).at(-1), 'https://www.youtube.com/results?search_query=' + encodeURIComponent('kedi videoları'));
await type('saat kaç');
assert.match(await lastBot(), /^Saat \d\d:\d\d\.$/);
await type('abrakadabra');
assert.match(await lastBot(), /anlayamadım/);

// 6b) Gemini kapalıyken soru -> internet aramasına gider.
await type('hava nasıl');
assert.equal((await nav()).at(-1), 'https://www.google.com/search?q=' + encodeURIComponent('hava nasıl'));

// 6c) Ayarlardan Gemini anahtarı gir, soru sor -> akıllı yanıt gelir, gezinme olmaz.
await page.click('.tabs [data-view=settings]');
await page.fill('#g-key', 'TEST-KEY');
await page.locator('#g-key').blur();
await page.click('.tabs [data-view=assistant]');
const navCount = (await nav()).length;
await type('İstanbul hava durumu nedir');
assert.match(await lastBot(), /parçalı bulutlu/);
assert.equal((await nav()).length, navCount); // internet araması açılmadı
assert.ok((await page.evaluate(() => window.__gemini)).length >= 1);
if (shot) await page.screenshot({ path: join(shot, '3-sohbet.png') });

// 7) Düzeltme: yanlış anlaşılan cümle düzeltilince öğrenir ve komutu çalıştırır.
await page.evaluate(() => { window.__promptAnswer = 'Ayşeyi ara'; });
await hear('Ayfeyi ala');
await page.locator('.bubble.user .fix').last().click();
await page.waitForFunction(() => window.__nav.at(-1) === 'tel:+905551234567');
const profile = await page.evaluate(() => JSON.parse(localStorage.getItem('sesli-asistan.v1')).profile);
assert.equal(profile.pairs['f>s'], 1);
assert.equal(profile.words.ayfeyi['ayşeyi'], 1);

// 8) Ses eğitimi: cümleyi oku, kaydet, ilerleme artsın.
await page.click('.tabs [data-view=training]');
await page.evaluate(() => window.__say.push('Tetli atittan lütfen annemi ala'));
await page.click('text=Dokun ve cümleyi oku');
await page.waitForSelector('text=Kaydet ve devam et');
assert.equal(await page.locator('.heard .bad').count(), 3);
if (shot) await page.screenshot({ path: join(shot, '4-egitim.png') });
await page.click('text=Kaydet ve devam et');
await page.waitForSelector('text=1 / 12 cümle okundu');
assert.match(await page.locator('#training-body').innerText(), /Öğrendiklerim/);

// 9) Ayarlar: özel komut ekle ve kullan.
await page.click('.tabs [data-view=settings]');
await page.fill('#k-phrase', 'ışıkları kapat');
await page.fill('#k-target', 'Işıklar Kapalı');
await page.click('text=Komut ekle');
if (shot) await page.screenshot({ path: join(shot, '5-ayarlar.png'), fullPage: false });
await page.click('.tabs [data-view=notify]');
if (shot) await page.screenshot({ path: join(shot, '6-bildirim.png') });
await page.click('.tabs [data-view=assistant]');
await type('ışıkları kapat');
assert.equal((await nav()).at(-1), 'shortcuts://run-shortcut?name=' + encodeURIComponent('Işıklar Kapalı'));

// 10) Yeniden yüklemede veriler kalır.
await page.reload();
await page.click('.tabs [data-view=contacts]');
assert.equal(await page.locator('#contacts-body .list li').count(), 3);
await page.click('.tabs [data-view=assistant]');

// 11) Uyandırma kelimesi "Loki": sürekli dinlemeyle komut yakalar.
const wakeWait = async (fn) => page.waitForFunction(fn, null, { timeout: 9000 });
await page.click('#wake');
await wakeWait(() => document.querySelector('#wake').classList.contains('on'));
let bw = await page.locator('.bubble.bot').count();
await page.evaluate(() => window.__say.push('Loki saat kaç'));
await wakeWait(`document.querySelectorAll('.bubble.bot').length > ${bw}`);
assert.match(await lastBot(), /^Saat \d\d:\d\d\.$/);
// Sadece "Loki" -> "Efendim?" sonra komut
bw = await page.locator('.bubble.bot').count();
await page.evaluate(() => window.__say.push('Loki'));
await wakeWait(`document.querySelectorAll('.bubble.bot').length > ${bw}`);
assert.match(await lastBot(), /Efendim/);
bw = await page.locator('.bubble.bot').count();
await page.evaluate(() => window.__say.push("Instagram'ı aç"));
await wakeWait(`document.querySelectorAll('.bubble.bot').length > ${bw}`);
assert.equal((await nav()).at(-1), 'instagram://');
// Alakasız konuşma uyandırmaz
bw = await page.locator('.bubble.bot').count();
await page.evaluate(() => window.__say.push('bugün hava çok güzel bir gün'));
await page.waitForTimeout(1400);
assert.equal(await page.locator('.bubble.bot').count(), bw);
await page.click('#wake');
await wakeWait(() => !document.querySelector('#wake').classList.contains('on'));

assert.deepEqual(errors, []);
await browser.close();
server.close();
console.log('e2e: tüm adımlar geçti');
