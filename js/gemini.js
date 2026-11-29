// Google Gemini ile akıllı sohbet (Jarvis gibi). Kullanıcının kendi ÜCRETSİZ API anahtarıyla çalışır.
// Anahtar yalnızca bu telefonda saklanır ve istek doğrudan Google'a gider; aradaki sunucumuz yoktur.
// Yalnızca sorduğunuz sorular Google'a iletilir — kişileriniz, komutlarınız değil.

const BASE = 'https://generativelanguage.googleapis.com/v1beta';
const DEFAULT_MODEL = 'gemini-flash-latest';

const SYSTEM_PROMPT =
  'Sen bir iPhone sesli asistanısın. Adın "Asistan". Kullanıcı Türkçe konuşuyor ve peltek olabilir, '
  + 'bu yüzden kelimeleri biraz yanlış duyulmuş olabilir; anlamı kestirip en olası soruyu yanıtla. '
  + 'Yanıtların sesli okunacağı için KISA, sade ve konuşma dilinde olsun: en çok 2-3 cümle, madde işareti '
  + 'ya da emoji kullanma, gereksiz giriş cümlesi kurma. Emin değilsen kısaca sor. Türkçe yanıt ver.';

/** İstek gövdesini kurar. history: [{role:'user'|'assistant', text}] */
function buildBody(history) {
  const contents = history
    .filter((m) => m.text && m.text.trim())
    .map((m) => ({ role: m.role === 'assistant' ? 'model' : 'user', parts: [{ text: m.text }] }));
  return {
    systemInstruction: { parts: [{ text: SYSTEM_PROMPT }] },
    contents,
    generationConfig: { temperature: 0.6, maxOutputTokens: 500, topP: 0.95 },
  };
}

/** Yanıt gövdesinden düz metni çıkarır (ya da engellenmişse açıklama). */
function extractText(data) {
  const cand = data && data.candidates && data.candidates[0];
  if (cand && cand.content && cand.content.parts) {
    const text = cand.content.parts.map((p) => p.text || '').join('').trim();
    if (text) return text;
  }
  if (data && data.promptFeedback && data.promptFeedback.blockReason) {
    return 'Bu soruya yanıt veremiyorum.';
  }
  if (cand && cand.finishReason === 'MAX_TOKENS') return 'Yanıt çok uzun oldu, daha kısa sorar mısınız?';
  return null;
}

function friendlyError(status, data) {
  const msg = (data && data.error && data.error.message) || '';
  if (status === 400 && /API key not valid|API_KEY_INVALID/i.test(msg)) {
    return { code: 'key', message: 'Gemini anahtarı geçersiz. Ayarlar\'dan doğru anahtarı yapıştırın.' };
  }
  if (status === 429) {
    return { code: 'quota', message: 'Gemini ücretsiz kullanım sınırına ulaşıldı. Biraz sonra tekrar deneyin.' };
  }
  if (status === 404) return { code: 'model', message: 'model-not-found' };
  if (status === 403) return { code: 'key', message: 'Gemini anahtarı bu modeli kullanamıyor. Ayarlar\'dan anahtarı kontrol edin.' };
  return { code: 'http', message: `Gemini\'ye ulaşılamadı (${status}). İnternetinizi kontrol edin.` };
}

async function call(path, key, { method = 'GET', body, signal, fetchImpl } = {}) {
  const f = fetchImpl || globalThis.fetch;
  const res = await f(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key },
    body: body ? JSON.stringify(body) : undefined,
    signal,
  });
  let data = null;
  try { data = await res.json(); } catch { /* boş gövde */ }
  return { ok: res.ok, status: res.status, data };
}

/** generateContent destekleyen bir "flash" modeli bulur; yoksa ilk uygun modeli döner. */
export async function discoverModel(key, fetchImpl) {
  const { ok, data } = await call('/models', key, { fetchImpl });
  if (!ok || !data || !Array.isArray(data.models)) return null;
  const usable = data.models.filter((m) =>
    (m.supportedGenerationMethods || []).includes('generateContent') && !/embedding|aqa|imagen|veo/i.test(m.name || ''));
  const name = (m) => (m.name || '').replace('models/', '');
  const flash = usable.filter((m) => /flash/i.test(name(m)));
  const pick = flash.find((m) => /latest/i.test(name(m)))
    || flash.sort((a, b) => name(b).localeCompare(name(a)))[0]
    || usable[0];
  return pick ? name(pick) : null;
}

/**
 * Soruyu Gemini'ye sorar.
 * opts: { key, model?, history, signal?, fetchImpl?, onModel? }
 * Dönen: { text } veya { error: { code, message } }
 * Model bulunamazsa otomatik keşif yapıp bir kez daha dener; bulduğu modeli onModel ile bildirir.
 */
export async function ask({ key, model, history, signal, fetchImpl, onModel }) {
  if (!key) return { error: { code: 'key', message: 'Önce Ayarlar\'dan ücretsiz Gemini anahtarınızı ekleyin.' } };
  const body = buildBody(history);
  const tryModel = async (m) => call(`/models/${encodeURIComponent(m)}:generateContent`, key, { method: 'POST', body, signal, fetchImpl });

  let used = model || DEFAULT_MODEL;
  let res;
  try {
    res = await tryModel(used);
    if (!res.ok && res.status === 404) {
      const found = await discoverModel(key, fetchImpl);
      if (found && found !== used) {
        used = found;
        res = await tryModel(used);
        if (res.ok && onModel) onModel(used);
      }
    } else if (res.ok && onModel && used !== model) {
      onModel(used);
    }
  } catch (e) {
    if (e && e.name === 'AbortError') return { error: { code: 'abort', message: '' } };
    return { error: { code: 'network', message: 'Gemini\'ye bağlanılamadı. İnternetinizi kontrol edin.' } };
  }

  if (!res.ok) return { error: friendlyError(res.status, res.data) };
  const text = extractText(res.data);
  if (!text) return { error: { code: 'empty', message: 'Gemini boş yanıt verdi, tekrar sorar mısınız?' } };
  return { text };
}

export { DEFAULT_MODEL };
