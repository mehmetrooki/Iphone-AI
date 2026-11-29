import test from 'node:test';
import assert from 'node:assert/strict';
import { ask, discoverModel } from '../js/gemini.js';

function fakeFetch(handler) {
  const calls = [];
  const f = async (url, opts) => {
    calls.push({ url, opts, body: opts.body ? JSON.parse(opts.body) : null });
    const r = handler(url, opts, calls.length);
    return { ok: r.status < 400, status: r.status, json: async () => r.data };
  };
  f.calls = calls;
  return f;
}

const ok = (text) => ({ status: 200, data: { candidates: [{ content: { parts: [{ text }] } }] } });

test('başarılı yanıt metni döner ve sistem komutu + geçmiş gönderilir', async () => {
  const f = fakeFetch(() => ok('İstanbul\'da hava yağmurlu.'));
  const res = await ask({ key: 'K', history: [{ role: 'user', text: 'hava nasıl' }], fetchImpl: f });
  assert.equal(res.text, 'İstanbul\'da hava yağmurlu.');
  const body = f.calls[0].body;
  assert.match(f.calls[0].url, /gemini-flash-latest:generateContent$/);
  assert.equal(f.calls[0].opts.headers['x-goog-api-key'], 'K');
  assert.match(body.systemInstruction.parts[0].text, /sesli asistan/i);
  assert.deepEqual(body.contents, [{ role: 'user', parts: [{ text: 'hava nasıl' }] }]);
});

test('geçmiş rolleri model/user olarak eşlenir', async () => {
  const f = fakeFetch(() => ok('cevap'));
  await ask({ key: 'K', history: [{ role: 'user', text: 'merhaba' }, { role: 'assistant', text: 'selam' }, { role: 'user', text: 'nasılsın' }], fetchImpl: f });
  assert.deepEqual(f.calls[0].body.contents.map((c) => c.role), ['user', 'model', 'user']);
});

test('404 olunca modeli keşfedip tekrar dener ve onModel bildirir', async () => {
  let picked = null;
  const f = fakeFetch((url, opts, n) => {
    if (n === 1) return { status: 404, data: { error: { message: 'not found' } } };
    if (url.endsWith('/models')) return { status: 200, data: { models: [
      { name: 'models/gemini-embedding', supportedGenerationMethods: ['embedContent'] },
      { name: 'models/gemini-2.5-flash', supportedGenerationMethods: ['generateContent'] },
      { name: 'models/gemini-flash-latest', supportedGenerationMethods: ['generateContent'] },
    ] } };
    return ok('bulundu');
  });
  const res = await ask({ key: 'K', model: 'eski-model', history: [{ role: 'user', text: 's' }], fetchImpl: f, onModel: (m) => { picked = m; } });
  assert.equal(res.text, 'bulundu');
  assert.equal(picked, 'gemini-flash-latest');
});

test('geçersiz anahtar dostça hata verir', async () => {
  const f = fakeFetch(() => ({ status: 400, data: { error: { message: 'API key not valid. Please pass a valid API key.' } } }));
  const res = await ask({ key: 'X', history: [{ role: 'user', text: 's' }], fetchImpl: f });
  assert.equal(res.error.code, 'key');
  assert.match(res.error.message, /anahtar/i);
});

test('kota ve ağ hataları', async () => {
  let f = fakeFetch(() => ({ status: 429, data: {} }));
  assert.equal((await ask({ key: 'X', history: [{ role: 'user', text: 's' }], fetchImpl: f })).error.code, 'quota');
  f = () => { throw new Error('boom'); };
  assert.equal((await ask({ key: 'X', history: [{ role: 'user', text: 's' }], fetchImpl: f })).error.code, 'network');
});

test('anahtar yoksa istek atılmaz', async () => {
  const res = await ask({ key: '', history: [{ role: 'user', text: 's' }], fetchImpl: () => { throw new Error('çağrılmamalı'); } });
  assert.equal(res.error.code, 'key');
});

test('discoverModel flash-latest tercih eder', async () => {
  const f = fakeFetch(() => ({ status: 200, data: { models: [
    { name: 'models/gemini-2.5-pro', supportedGenerationMethods: ['generateContent'] },
    { name: 'models/gemini-flash-latest', supportedGenerationMethods: ['generateContent'] },
  ] } }));
  assert.equal(await discoverModel('K', f), 'gemini-flash-latest');
});
