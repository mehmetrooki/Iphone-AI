package com.sesliasistan.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Google Gemini ile akıllı yanıt. Kullanıcının kendi ücretsiz anahtarıyla, doğrudan Google'a. */
object Gemini {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"
    private const val DEFAULT_MODEL = "gemini-flash-latest"
    private const val SYSTEM =
        "Sen bir Android sesli asistanısın. Kullanıcı Türkçe konuşuyor ve peltek olabilir; anlamı kestirip " +
        "en olası soruyu yanıtla. Yanıtın sesli okunacağı için KISA ve sade olsun: en çok 2-3 cümle, madde " +
        "işareti ya da emoji yok. Türkçe yanıt ver."

    data class Result(val text: String?, val error: String?, val model: String?)

    private fun post(model: String, key: String, body: JSONObject): Pair<Int, JSONObject?> {
        val url = URL("$BASE/models/$model:generateContent")
        val con = url.openConnection() as HttpURLConnection
        con.requestMethod = "POST"
        con.connectTimeout = 15000
        con.readTimeout = 30000
        con.setRequestProperty("Content-Type", "application/json")
        con.setRequestProperty("x-goog-api-key", key)
        con.doOutput = true
        con.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = con.responseCode
        val stream = if (code < 400) con.inputStream else con.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        val json = if (text.isNotBlank()) try { JSONObject(text) } catch (_: Exception) { null } else null
        con.disconnect()
        return Pair(code, json)
    }

    private fun extract(data: JSONObject?): String? {
        val cands = data?.optJSONArray("candidates") ?: return null
        if (cands.length() == 0) return null
        val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return null
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text", ""))
        val t = sb.toString().trim()
        return if (t.isEmpty()) null else t
    }

    private fun discover(key: String): String? {
        try {
            val url = URL("$BASE/models")
            val con = url.openConnection() as HttpURLConnection
            con.setRequestProperty("x-goog-api-key", key)
            con.connectTimeout = 15000; con.readTimeout = 20000
            if (con.responseCode >= 400) return null
            val data = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
            val models = data.optJSONArray("models") ?: return null
            var fallback: String? = null
            for (i in 0 until models.length()) {
                val m = models.getJSONObject(i)
                val name = m.optString("name").removePrefix("models/")
                val methods = m.optJSONArray("supportedGenerationMethods")
                var genOk = false
                if (methods != null) for (j in 0 until methods.length()) if (methods.getString(j) == "generateContent") genOk = true
                if (!genOk || Regex("embedding|aqa|imagen|veo").containsMatchIn(name)) continue
                if (name.contains("flash")) {
                    if (name.contains("latest")) return name
                    if (fallback == null) fallback = name
                } else if (fallback == null) fallback = name
            }
            return fallback
        } catch (_: Exception) {
            return null
        }
    }

    /** history: Pair(role, text) listesi. role: "user" ya da "assistant". Ağ çağrısı — arka planda çağırın. */
    fun ask(key: String, model: String?, history: List<Pair<String, String>>): Result {
        if (key.isBlank()) return Result(null, "Önce Ayarlar'dan ücretsiz Gemini anahtarınızı ekleyin.", null)
        val contents = JSONArray()
        for ((role, text) in history) {
            if (text.isBlank()) continue
            val o = JSONObject()
            o.put("role", if (role == "assistant") "model" else "user")
            o.put("parts", JSONArray().put(JSONObject().put("text", text)))
            contents.put(o)
        }
        val body = JSONObject()
        body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
        body.put("contents", contents)
        body.put("generationConfig", JSONObject().put("temperature", 0.6).put("maxOutputTokens", 500))

        var used = if (model.isNullOrBlank()) DEFAULT_MODEL else model
        try {
            var (code, data) = post(used, key, body)
            if (code == 404) {
                val found = discover(key)
                if (found != null && found != used) { used = found; val r = post(used, key, body); code = r.first; data = r.second }
            }
            if (code >= 400) {
                val msg = data?.optJSONObject("error")?.optString("message") ?: ""
                return when {
                    code == 400 && msg.contains("API key not valid", true) -> Result(null, "Gemini anahtarı geçersiz. Ayarlar'dan düzeltin.", null)
                    code == 429 -> Result(null, "Gemini ücretsiz sınırına ulaşıldı. Biraz sonra deneyin.", null)
                    code == 403 -> Result(null, "Gemini anahtarı bu modeli kullanamıyor.", null)
                    else -> Result(null, "Gemini'ye ulaşılamadı ($code).", null)
                }
            }
            val text = extract(data) ?: return Result(null, "Gemini boş yanıt verdi.", null)
            return Result(text, null, used)
        } catch (e: Exception) {
            return Result(null, "Gemini'ye bağlanılamadı. İnternetinizi kontrol edin.", null)
        }
    }
}
