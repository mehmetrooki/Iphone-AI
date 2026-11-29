import test from 'node:test';
import assert from 'node:assert/strict';
import { parse, yesNo, parseBest, detectWake } from '../js/nlu.js';
import { APPS } from '../js/apps.js';
import { emptyProfile, learn } from '../js/profile.js';

const contacts = [
  { name: 'Ahmet Yılmaz', phone: '0555 111 22 33', aliases: [] },
  { name: 'Ayşe', phone: '+90 532 000 00 01', aliases: [] },
  { name: 'Annem', phone: '05321112233', aliases: ['anne'] },
  { name: 'Sezer', phone: '05330000000', aliases: [] },
  { name: 'Zeynep Kaya', phone: '05440000000', email: 'zeynep@example.com', aliases: [] },
  { name: 'Burak', phone: '05550000000', aliases: [] },
];
const ctx = (extra = {}) => ({ contacts, apps: APPS, commands: [], profile: emptyProfile(), ...extra });

test('arama: kesmeli ve keşmesiz ekler', () => {
  let r = parse("Ahmet'i ara", ctx());
  assert.equal(r.intent, 'call');
  assert.equal(r.contact.name, 'Ahmet Yılmaz');
  assert.equal(r.exact, true);
  r = parse('annemi arar mısın', ctx());
  assert.equal(r.contact.name, 'Annem');
  r = parse('Lütfen Ayşeyi ara.', ctx());
  assert.equal(r.contact.name, 'Ayşe');
  r = parse('Burağı ara', ctx());
  assert.equal(r.contact.name, 'Burak');
});

test('arama: tam ad, görüntülü, numara', () => {
  let r = parse("Zeynep Kaya'yı görüntülü ara", ctx());
  assert.equal(r.intent, 'call');
  assert.equal(r.video, true);
  assert.equal(r.contact.name, 'Zeynep Kaya');
  r = parse('0555 123 45 67 ara', ctx());
  assert.equal(r.number, '05551234567');
  r = parse('112 ara', ctx());
  assert.equal(r.number, '112');
});

test('arama: peltek tanıma (s->t, r->l) yine de kişiyi bulur', () => {
  const r = parse("Tezel'i ala", ctx());
  assert.equal(r.intent, 'call');
  assert.equal(r.contact.name, 'Sezer');
  assert.equal(r.exact, false);
});

test('arama: kişi yoksa sorgu döner', () => {
  const r = parse('en yakın eczaneyi ara', ctx());
  assert.equal(r.intent, 'call');
  assert.equal(r.contact, null);
  assert.equal(r.query, 'en yakın eczaneyi');
});

test('mesaj: farklı söz dizimleri', () => {
  let r = parse("Ahmet'e mesaj gönder yarın geliyorum", ctx());
  assert.deepEqual([r.intent, r.channel, r.contact.name, r.body], ['message', 'sms', 'Ahmet Yılmaz', 'Yarın geliyorum']);
  r = parse("Ayşe'ye yarın saat sekizde geliyorum yaz", ctx());
  assert.deepEqual([r.intent, r.contact.name, r.body], ['message', 'Ayşe', 'Yarın saat sekizde geliyorum']);
  r = parse("Anneme geç kalacağım diye mesaj at", ctx());
  assert.deepEqual([r.intent, r.contact.name, r.body], ['message', 'Annem', 'Geç kalacağım']);
  r = parse("Ahmet'e mesaj yaz", ctx());
  assert.deepEqual([r.intent, r.contact.name, r.body], ['message', 'Ahmet Yılmaz', '']);
});

test('mesaj: WhatsApp ve Telegram', () => {
  let r = parse("WhatsApp'tan Ayşe'ye toplantı üçte başlıyor yaz", ctx());
  assert.deepEqual([r.intent, r.channel, r.contact.name, r.body], ['message', 'whatsapp', 'Ayşe', 'Toplantı üçte başlıyor']);
  r = parse("Ahmet'e vatsaptan mesaj gönder neredesin", ctx());
  assert.deepEqual([r.channel, r.contact.name, r.body], ['whatsapp', 'Ahmet Yılmaz', 'Neredesin']);
  r = parse("Whats App'tan Ayşe'ye selam yaz", ctx());
  assert.deepEqual([r.channel, r.contact.name, r.body], ['whatsapp', 'Ayşe', 'Selam']);
  r = parse("Telegram'dan Burak'a geliyorum yaz", ctx());
  assert.deepEqual([r.channel, r.contact.name, r.body], ['telegram', 'Burak', 'Geliyorum']);
  r = parse("WhatsApp'tan Ahmet'i ara", ctx());
  assert.deepEqual([r.intent, r.channel, r.contact.name], ['call', 'whatsapp', 'Ahmet Yılmaz']);
});

test('e-posta', () => {
  const r = parse("Zeynep'e e-posta gönder rapor hazır", ctx());
  assert.deepEqual([r.intent, r.contact.name, r.body], ['email', 'Zeynep Kaya', 'Rapor hazır']);
});

test('uygulama açma', () => {
  let r = parse("Instagram'ı aç", ctx());
  assert.deepEqual([r.intent, r.app.id], ['open', 'instagram']);
  r = parse('instagram uygulamasını açar mısın', ctx());
  assert.equal(r.app.id, 'instagram');
  r = parse("WhatsApp'ı aç", ctx());
  assert.deepEqual([r.intent, r.app.id], ['open', 'whatsapp']);
  r = parse('Mesajları aç', ctx());
  assert.equal(r.app.id, 'messages');
  r = parse('app store aç', ctx());
  assert.equal(r.app.id, 'appstore');
  r = parse('fotoğrafları aç', ctx());
  assert.equal(r.app.id, 'photos');
  r = parse('bilinmeyen oyun aç', ctx());
  assert.deepEqual([r.intent, r.app, r.name], ['open', null, 'bilinmeyen oyun']);
});

test('arama platformları ve yol tarifi', () => {
  let r = parse("YouTube'da kedi videoları ara", ctx());
  assert.deepEqual([r.intent, r.platform, r.query], ['search', 'youtube', 'kedi videoları']);
  r = parse("internette hava durumu ara", ctx());
  assert.deepEqual([r.platform, r.query], ['google', 'hava durumu']);
  r = parse("Spotify'da Tarkan'ı çal", ctx());
  assert.deepEqual([r.platform, r.query], ['spotify', 'Tarkan']);
  r = parse('En yakın eczaneye yol tarifi ver', ctx());
  assert.deepEqual([r.intent, r.destination], ['directions', 'En yakın eczaneye']);
  r = parse("Ankara'ya nasıl giderim", ctx());
  assert.deepEqual([r.intent, r.destination], ['directions', 'Ankara']);
  r = parse('yapay zeka nedir', ctx());
  assert.deepEqual([r.intent, r.platform, r.query], ['search', 'google', 'yapay zeka nedir']);
});

test('yerel komutlar ve özel komutlar', () => {
  assert.equal(parse('saat kaç', ctx()).intent, 'time');
  assert.equal(parse('bugün günlerden ne', ctx()).intent, 'date');
  assert.equal(parse('yardım', ctx()).intent, 'help');
  assert.equal(parse('iptal', ctx()).intent, 'cancel');
  const commands = [{ phrase: 'ışıkları kapat', type: 'shortcut', target: 'Işıklar Kapalı' }];
  let r = parse('ışıkları kapat', ctx({ commands }));
  assert.deepEqual([r.intent, r.command.target], ['custom', 'Işıklar Kapalı']);
  r = parse('Alarm kestirmesini çalıştır', ctx());
  assert.deepEqual([r.intent, r.name], ['shortcut', 'Alarm']);
  assert.equal(parse('bugün ne güzel bir gün', ctx()).intent, 'unknown');
});

test('aynı ada sahip kişiler belirsiz döner', () => {
  const two = [...contacts, { name: 'Ahmet Kaya', phone: '1', aliases: [] }];
  let r = parse("Ahmet'i ara", ctx({ contacts: two }));
  assert.equal(r.contact, null);
  assert.equal(r.ambiguous.length, 2);
  r = parse("Ahmet Kaya'yı ara", ctx({ contacts: two }));
  assert.equal(r.contact.name, 'Ahmet Kaya');
});

test('evet / hayır', () => {
  const p = emptyProfile();
  assert.equal(yesNo('evet', p), 'yes');
  assert.equal(yesNo('Tamam gönder', p), 'yes');
  assert.equal(yesNo('hayır', p), 'no');
  assert.equal(yesNo('hayıl', p), 'no'); // r -> l
  assert.equal(yesNo('evet değil yarın geleceğim diyecektim aslında', p), null);
});

test('ses eğitimi: öğrenilen karışmalar eşleşmeyi iyileştirir', () => {
  const profile = emptyProfile();
  // Eğitimden önce "Fefer" (s->f bilinen, z->f bilinmeyen karışma) Sezer ile eşleşmez.
  let r = parse("Fefer'i ara", { contacts, apps: [], profile });
  assert.equal(r.contact, null);
  const res = learn(profile, 'Zaman zor zeytin sesli', 'Faman for feytin sesli');
  assert.equal(res.similarity, 0.25);
  assert.equal(profile.pairs['f>z'], 3);
  assert.equal(profile.words['faman']['zaman'], 1);
  // Kullanıcının z sesinin "f" duyulduğu öğrenildi: artık eşleşir, ama onay istenir.
  r = parse("Fefer'i ara", { contacts, apps: [], profile });
  assert.equal(r.contact.name, 'Sezer');
  assert.equal(r.exact, false);
});

test('alternatifler arasından en iyisi seçilir', () => {
  const r = parseBest(['ahmedi yara', "Ahmet'i ara"], ctx());
  assert.equal(r.intent, 'call');
  assert.equal(r.contact.name, 'Ahmet Yılmaz');
  assert.equal(r.heard, "Ahmet'i ara");
});

test('uyandırma kelimesi algılama (Loki) ve peltek toleransı', () => {
  const p = emptyProfile();
  assert.deepEqual(detectWake('Loki annemi ara', p), { command: 'annemi ara' });
  assert.deepEqual(detectWake('hey Loki Instagram\'ı aç', p), { command: "Instagram'ı aç" });
  assert.deepEqual(detectWake('loki', p), { command: '' });
  assert.deepEqual(detectWake('hi loki', p), { command: '' });
  // peltek: r/n/l karışmaları ve benzer sesler
  assert.ok(detectWake('loti annemi ara', p));
  assert.ok(detectWake('noki saat kaç', p));
  // alakasız konuşma tetiklememeli
  assert.equal(detectWake('bugün hava çok güzel', p), null);
  assert.equal(detectWake('kola içmek istiyorum', p), null);
  // özel uyandırma kelimesi
  assert.deepEqual(detectWake('asistan ışıkları kapat', p, 'asistan'), { command: 'ışıkları kapat' });
});
