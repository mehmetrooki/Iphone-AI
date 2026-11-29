import test from 'node:test';
import assert from 'node:assert/strict';
import { tokenize, fold } from '../js/text.js';
import { distance } from '../js/fuzzy.js';
import { emptyProfile, learn, applyWordMap, profileSummary } from '../js/profile.js';
import { buildAction, phoneIntl, dialable } from '../js/actions.js';
import { parseVCards } from '../js/vcard.js';

test('fold ve tokenize', () => {
  assert.equal(fold('İSTANBUL Çağrı Işık'), 'istanbul cagri isik');
  const t = tokenize("Ayşe’ye, mesaj gönder: “selam”!");
  assert.deepEqual(t.map((x) => x.key), ['ayseye', 'mesaj', 'gonder', 'selam']);
  assert.deepEqual([t[0].stem, t[0].suffix, t[0].raw], ['ayse', 'ye', "Ayşe'ye"]);
  assert.equal(t[3].raw, 'selam');
});

test('ağırlıklı mesafe', () => {
  const p = emptyProfile();
  assert.equal(distance('sezer', 'sezer', p), 0);
  assert.equal(distance('tezer', 'sezer', p), 0.5);
  assert.equal(distance('mezer', 'sezer', p), 1);
  p.pairs['m>s'] = 3;
  assert.equal(distance('mezer', 'sezer', p), 0.1);
});

test('kelime haritası en az iki örnekten sonra uygulanır', () => {
  const p = emptyProfile();
  learn(p, 'yarın geliyorum', 'yalın geliyorum');
  assert.equal(applyWordMap('Yalın geliyorum.', p), 'Yalın geliyorum.');
  learn(p, 'yarın geliyorum', 'yalın geliyorum');
  assert.equal(applyWordMap('Yalın geliyorum, yalın.', p), 'Yarın geliyorum, yarın.');
  const s = profileSummary(p);
  assert.equal(s.samples, 2);
  assert.equal(s.accuracy, 0.5);
  assert.deepEqual(s.sounds[0], { heard: 'l', meant: 'r', n: 2 });
});

test('telefon biçimleri', () => {
  assert.equal(phoneIntl('0555 123 45 67'), '905551234567');
  assert.equal(phoneIntl('555 123 45 67'), '905551234567');
  assert.equal(phoneIntl('+49 151 2345678'), '491512345678');
  assert.equal(phoneIntl('0090 555 123 45 67'), '905551234567');
  assert.equal(dialable('112'), '112');
  assert.equal(dialable('0555 123 45 67'), '+905551234567');
});

test('bağlantı üretimi', () => {
  const c = { name: 'Ayşe', phone: '0555 123 45 67', email: 'a@example.com' };
  assert.equal(buildAction({ intent: 'call', contact: c }).url, 'tel:+905551234567');
  assert.equal(buildAction({ intent: 'call', contact: c, video: true }).url, 'facetime://+905551234567');
  assert.equal(buildAction({ intent: 'message', channel: 'sms', contact: c, body: 'Selam, nasılsın?' }).url,
    'sms:+905551234567&body=Selam%2C%20nas%C4%B1ls%C4%B1n%3F');
  assert.equal(buildAction({ intent: 'message', channel: 'whatsapp', contact: c, body: 'a b' }).url,
    'whatsapp://send?phone=905551234567&text=a%20b');
  assert.equal(buildAction({ intent: 'message', channel: 'sms', contact: c, body: 'hey' }, { smsShortcut: 'Mesaj Gönder' }).url,
    'shortcuts://run-shortcut?name=Mesaj%20G%C3%B6nder&input=text&text=%2B905551234567%0Ahey');
  assert.equal(buildAction({ intent: 'email', contact: c, body: 'x' }).url, 'mailto:a@example.com?body=x');
  assert.equal(buildAction({ intent: 'search', platform: 'youtube', query: 'kedi' }).url,
    'https://www.youtube.com/results?search_query=kedi');
  assert.equal(buildAction({ intent: 'directions', destination: 'Kadıköy' }).url, 'maps://?daddr=Kad%C4%B1k%C3%B6y&dirflg=d');
  assert.ok(buildAction({ intent: 'call', contact: { name: 'X' } }).error);
  assert.ok(buildAction({ intent: 'open', app: null, name: 'oyun' }).error);
});

test('vCard okuma', () => {
  const vcf = [
    'BEGIN:VCARD', 'VERSION:3.0', 'N:Yılmaz;Ahmet;;;', 'FN:Ahmet Yılmaz',
    'TEL;type=HOME:0212 000 00 00', 'item1.TEL;type=CELL;type=pref:+90 555 111 22 33',
    'EMAIL;type=INTERNET:ahmet@example.com', 'END:VCARD',
    'BEGIN:VCARD', 'VERSION:2.1', 'N;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:;Ay=C5=9Fe;;;', 'TEL;CELL:05320000001', 'END:VCARD',
    'BEGIN:VCARD', 'FN:Numarasız', 'END:VCARD',
  ].join('\r\n');
  const list = parseVCards(vcf);
  assert.equal(list.length, 2);
  assert.deepEqual(list[0], { name: 'Ahmet Yılmaz', phone: '+905551112233', email: 'ahmet@example.com', aliases: [] });
  assert.equal(list[1].name, 'Ayşe');
});
