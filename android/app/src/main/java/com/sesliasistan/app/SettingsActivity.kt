package com.sesliasistan.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SettingsActivity : android.app.Activity() {

    private lateinit var store: Store
    private lateinit var profile: VoiceProfile
    private var rec: Recognizer? = null

    private val training = listOf(
        "Sesli asistan lütfen annemi ara.",
        "Ayşe'ye mesaj gönder yarın saat sekizde geliyorum.",
        "WhatsApp'tan Hasan'a yaz toplantı saat üçte başlıyor.",
        "Instagram uygulamasını aç.",
        "YouTube'da en sevdiğim şarkıyı ara.",
        "Jale ve Rıza garajda arabayı çalıştırdı.",
        "Sıcak bir çay ve taze simit almak istiyorum.",
        "Zeynep'i görüntülü ara, sonra Burak'a mesaj at."
    )
    private lateinit var trainLabel: TextView
    private lateinit var trainResult: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        profile = store.loadProfile()
        setContentView(buildUi())
    }

    override fun onDestroy() { rec?.destroy(); super.onDestroy() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun header(t: String) = TextView(this).apply {
        text = t; textSize = 19f; setTextColor(Color.WHITE); setPadding(0, dp(18), 0, dp(6))
    }
    private fun hint(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(Color.parseColor("#9fb0c0")); setPadding(0, 0, 0, dp(6))
    }
    private fun check(label: String, initial: Boolean, onChange: (Boolean) -> Unit) = CheckBox(this).apply {
        text = label; setTextColor(Color.WHITE); isChecked = initial
        setOnCheckedChangeListener { _, b -> onChange(b) }
    }
    private fun field(initial: String, hintText: String, password: Boolean = false): EditText = EditText(this).apply {
        setText(initial); hint = hintText; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#9fb0c0"))
        if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f1720"))
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        root.addView(TextView(this).apply { text = "Ayarlar"; textSize = 24f; setTextColor(Color.WHITE) })

        // Tercihler
        root.addView(header("Tercihler"))
        root.addView(check("Sesli yanıt", store.ttsOn) { store.ttsOn = it })
        root.addView(check("Her zaman onay sor (arama/mesaj)", store.confirmAlways) { store.confirmAlways = it })
        root.addView(hint("Uyandırma kelimesi"))
        val wake = field(store.wakeWord, "Loki")
        root.addView(wake)
        root.addView(hint("Ülke kodu (WhatsApp için)"))
        val cc = field(store.countryCode, "90")
        root.addView(cc)

        // Gemini
        root.addView(header("Akıllı yanıtlar (Gemini)"))
        root.addView(hint("Komut olmayan soruları Google Gemini yanıtlar. Ücretsiz anahtar: aistudio.google.com/apikey"))
        root.addView(check("Akıllı yanıtları aç", store.aiOn) { store.aiOn = it })
        val gkey = field(store.geminiKey, "AI… ile başlayan anahtar", password = true)
        root.addView(gkey)
        root.addView(Button(this).apply {
            text = "Ücretsiz anahtar al"
            setOnClickListener { open("https://aistudio.google.com/apikey") }
        })

        // Bildirim okuma
        root.addView(header("Bildirimleri okuma"))
        root.addView(hint("Önce bildirim erişimine izin verin, sonra okunacak uygulamaları seçin. İsterseniz yalnızca " +
            "belirli kişiler okunsun diye alttaki kutuya kişi adları yazın (virgülle)."))
        root.addView(check("Bildirim okumayı aç", store.notifyEnabled) { store.notifyEnabled = it })
        root.addView(Button(this).apply {
            text = "Bildirim erişimi ver"
            setOnClickListener { try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {} }
        })
        root.addView(hint("Yalnızca şu kişiler (boş = seçili uygulamaların hepsi):"))
        val notifyContacts = field(store.notifyContacts.joinToString(", "), "ör. Ahmet, Ayşe")
        root.addView(notifyContacts)
        root.addView(hint("Okunacak uygulamalar:"))
        val selected = HashSet(store.notifyApps)
        for (app in Device.readApps(this)) {
            if (app.pkg == packageName) continue
            root.addView(CheckBox(this).apply {
                text = app.label; setTextColor(Color.WHITE); isChecked = selected.contains(app.pkg)
                setOnCheckedChangeListener { _, b ->
                    if (b) selected.add(app.pkg) else selected.remove(app.pkg)
                    store.notifyApps = HashSet(selected)
                }
            })
        }

        // Ses eğitimi
        root.addView(header("Ses eğitimi"))
        root.addView(hint("Aşağıdaki cümleyi okuyun; asistan sizin söyleyişinizi öğrenir ve komutları daha iyi anlar."))
        trainLabel = TextView(this).apply { textSize = 17f; setTextColor(Color.WHITE) }
        trainResult = TextView(this).apply { textSize = 14f; setTextColor(Color.parseColor("#9fb0c0")) }
        updateTrainLabel()
        root.addView(trainLabel)
        root.addView(Button(this).apply { text = "🎤 Dinle ve oku"; setOnClickListener { recordTraining() } })
        root.addView(trainResult)

        // Kaydet
        root.addView(header("Pil"))
        root.addView(hint("“Loki” arka planda sürekli dinleyebilsin diye uygulamayı pil kısıtlamasından çıkarın."))
        root.addView(Button(this).apply {
            text = "Pil optimizasyonundan çıkar"
            setOnClickListener {
                try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {}
            }
        })

        root.addView(Button(this).apply {
            text = "Kaydet"
            setOnClickListener {
                store.wakeWord = wake.text.toString()
                store.countryCode = cc.text.toString()
                store.geminiKey = gkey.text.toString()
                store.notifyContacts = notifyContacts.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                finish()
            }
        })
        scroll.addView(root)
        return scroll
    }

    private fun updateTrainLabel() {
        val idx = store.trainingIndex % training.size
        trainLabel.text = "Cümle ${idx + 1}: " + training[idx]
        val acc = profile.accuracy
        trainResult.text = if (profile.samples > 0)
            "${profile.samples} cümle okundu" + (if (acc != null) ", doğruluk %${Math.round(acc * 100)}" else "")
        else ""
    }

    private fun recordTraining() {
        if (!Recognizer.available(this)) { trainResult.text = "Bu cihazda ses tanıma yok."; return }
        val sentence = training[store.trainingIndex % training.size]
        trainResult.text = "Dinliyorum… cümleyi okuyun"
        val r = Recognizer(this)
        r.onResult = { alts ->
            if (alts.isNotEmpty()) {
                val res = profile.learn(sentence, alts[0])
                store.saveProfile(profile)
                store.trainingIndex += 1
                updateTrainLabel()
                trainResult.text = "Duyulan: “${alts[0]}” — doğruluk %${Math.round(res.similarity * 100)}. Devam edebilirsiniz."
            }
        }
        r.onError = { trainResult.text = "Duyulamadı, tekrar deneyin." }
        r.once()
        rec = r
    }

    private fun open(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
    }
}
