package com.sesliasistan.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Tüm ayar ve veriler cihazda (SharedPreferences) tutulur; hiçbir sunucuya gönderilmez. */
class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("sesli_asistan", Context.MODE_PRIVATE)

    var ttsOn: Boolean
        get() = sp.getBoolean("tts", true)
        set(v) { sp.edit().putBoolean("tts", v).apply() }

    var aiOn: Boolean
        get() = sp.getBoolean("ai", true)
        set(v) { sp.edit().putBoolean("ai", v).apply() }

    var confirmAlways: Boolean
        get() = sp.getBoolean("confirm", false)
        set(v) { sp.edit().putBoolean("confirm", v).apply() }

    var wakeWord: String
        get() = sp.getString("wakeWord", "Loki") ?: "Loki"
        set(v) { sp.edit().putString("wakeWord", if (v.isBlank()) "Loki" else v.trim()).apply() }

    var geminiKey: String
        get() = sp.getString("geminiKey", "") ?: ""
        set(v) { sp.edit().putString("geminiKey", v.trim()).apply() }

    var geminiModel: String
        get() = sp.getString("geminiModel", "") ?: ""
        set(v) { sp.edit().putString("geminiModel", v).apply() }

    var countryCode: String
        get() = sp.getString("cc", "90") ?: "90"
        set(v) { sp.edit().putString("cc", v.ifBlank { "90" }).apply() }

    var trainingIndex: Int
        get() = sp.getInt("trainingIndex", 0)
        set(v) { sp.edit().putInt("trainingIndex", v).apply() }

    var wakeEnabled: Boolean
        get() = sp.getBoolean("wakeEnabled", false)
        set(v) { sp.edit().putBoolean("wakeEnabled", v).apply() }

    /** Bildirimleri okunacak uygulamaların paket adları. */
    var notifyApps: Set<String>
        get() = sp.getStringSet("notifyApps", emptySet()) ?: emptySet()
        set(v) { sp.edit().putStringSet("notifyApps", v).apply() }

    /** Boşsa seçili uygulamaların tüm bildirimleri; doluysa yalnızca adı eşleşen gönderenler okunur. */
    var notifyContacts: List<String>
        get() = (sp.getString("notifyContacts", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }
        set(v) { sp.edit().putString("notifyContacts", v.joinToString(",")).apply() }

    var notifyEnabled: Boolean
        get() = sp.getBoolean("notifyEnabled", true)
        set(v) { sp.edit().putBoolean("notifyEnabled", v).apply() }

    /** Son çökme özeti (teşhis için). */
    var lastCrash: String
        get() = sp.getString("lastCrash", "") ?: ""
        set(v) { sp.edit().putString("lastCrash", v).apply() }

    /** Elle eklenen kişiler (cihaz rehberine ek olarak; takma adlar için). */
    fun manualContacts(): List<Contact> {
        val arr = JSONArray(sp.getString("contacts", "[]"))
        val out = ArrayList<Contact>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val aliases = ArrayList<String>()
            val a = o.optJSONArray("aliases")
            if (a != null) for (j in 0 until a.length()) aliases.add(a.getString(j))
            out.add(Contact(o.optString("name"), o.optString("phone"), aliases))
        }
        return out
    }

    fun setManualContacts(list: List<Contact>) {
        val arr = JSONArray()
        for (c in list) {
            val o = JSONObject()
            o.put("name", c.name); o.put("phone", c.phone)
            o.put("aliases", JSONArray(c.aliases))
            arr.put(o)
        }
        sp.edit().putString("contacts", arr.toString()).apply()
    }

    // --- ses profili ---
    fun loadProfile(): VoiceProfile {
        val p = VoiceProfile()
        val o = JSONObject(sp.getString("profile", "{}"))
        val pairs = o.optJSONObject("pairs")
        if (pairs != null) for (k in pairs.keys()) p.pairs[k] = pairs.getInt(k)
        p.samples = o.optInt("samples", 0)
        p.okWords = o.optInt("okWords", 0)
        p.totalWords = o.optInt("totalWords", 0)
        return p
    }

    fun saveProfile(p: VoiceProfile) {
        val o = JSONObject()
        val pairs = JSONObject()
        for ((k, v) in p.pairs) pairs.put(k, v)
        o.put("pairs", pairs)
        o.put("samples", p.samples)
        o.put("okWords", p.okWords)
        o.put("totalWords", p.totalWords)
        sp.edit().putString("profile", o.toString()).apply()
    }
}
