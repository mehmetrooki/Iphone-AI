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
        text = t.uppercase(TR.LOCALE); textSize = 14f; setTextColor(Ui.ACCENT); setPadding(0, dp(20), 0, dp(6))
        typeface = android.graphics.Typeface.MONOSPACE; letterSpacing = 0.12f
    }
    private fun hint(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(Ui.MUTED); setPadding(0, 0, 0, dp(6))
    }
    private fun check(label: String, initial: Boolean, onChange: (Boolean) -> Unit) = CheckBox(this).apply {
        text = label; setTextColor(Ui.INK); isChecked = initial
        setOnCheckedChangeListener { _, b -> onChange(b) }
    }
    private fun field(initial: String, hintText: String, password: Boolean = false): EditText = EditText(this).apply {
        setText(initial); hint = hintText; setTextColor(Ui.INK); setHintTextColor(Ui.MUTED)
        background = Ui.pill(this@SettingsActivity, Ui.PANEL, Ui.PANEL_BORDER, 20f)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }
    private fun btn(label: String, primary: Boolean = false, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 15f; gravity = android.view.Gravity.CENTER
        setTextColor(if (primary) Ui.BG0 else Ui.INK)
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        background = if (primary) Ui.primaryButton(this@SettingsActivity) else Ui.pill(this@SettingsActivity, Ui.PANEL, Ui.PANEL_BORDER)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        layoutParams = lp
        setOnClickListener { onClick() }
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.screenBackground()
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        root.addView(TextView(this).apply { text = "AYARLAR"; textSize = 22f; setTextColor(Ui.INK); typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD); letterSpacing = 0.2f })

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
        root.addView(btn("Ücretsiz anahtar al") { open("https://aistudio.google.com/apikey") })

        // Bildirim okuma
        root.addView(header("Bildirimleri okuma"))
        root.addView(hint("Önce bildirim erişimine izin verin, sonra okunacak uygulamaları seçin. İsterseniz yalnızca " +
            "belirli kişiler okunsun diye alttaki kutuya kişi adları yazın (virgülle)."))
        root.addView(check("Bildirim okumayı aç", store.notifyEnabled) { store.notifyEnabled = it })
        root.addView(btn("Bildirim erişimi ver", true) { try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {} })
        root.addView(hint("Yalnızca şu kişiler (boş = seçili uygulamaların hepsi):"))
        val notifyContacts = field(store.notifyContacts.joinToString(", "), "ör. Ahmet, Ayşe")
        root.addView(notifyContacts)
        root.addView(hint("Okunacak uygulamalar:"))
        val selected = HashSet(store.notifyApps)
        for (app in Device.readApps(this)) {
            if (app.pkg == packageName) continue
            root.addView(CheckBox(this).apply {
                text = app.label; setTextColor(Ui.INK); isChecked = selected.contains(app.pkg)
                setOnCheckedChangeListener { _, b ->
                    if (b) selected.add(app.pkg) else selected.remove(app.pkg)
                    store.notifyApps = HashSet(selected)
                }
            })
        }

        // Ses eğitimi
        root.addView(header("Ses eğitimi"))
        root.addView(hint("Aşağıdaki cümleyi okuyun; asistan sizin söyleyişinizi öğrenir ve komutları daha iyi anlar."))
        trainLabel = TextView(this).apply { textSize = 17f; setTextColor(Ui.INK) }
        trainResult = TextView(this).apply { textSize = 14f; setTextColor(Ui.ACCENT) }
        updateTrainLabel()
        root.addView(trainLabel)
        root.addView(btn("🎤 Dinle ve oku", true) { recordTraining() })
        root.addView(trainResult)

        // Kaydet
        root.addView(header("Pil"))
        root.addView(hint("“Loki” arka planda sürekli dinleyebilsin diye uygulamayı pil kısıtlamasından çıkarın."))
        root.addView(btn("Pil optimizasyonundan çıkar") { try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {} })

        root.addView(btn("Kaydet", true) {
            store.wakeWord = wake.text.toString()
            store.countryCode = cc.text.toString()
            store.geminiKey = gkey.text.toString()
            store.notifyContacts = notifyContacts.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            finish()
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
        r.onError = { code ->
            trainResult.text = when (code) {
                android.speech.SpeechRecognizer.ERROR_CLIENT ->
                    "Ses tanıma başlatılamadı. “Google” ve “Speech Services by Google” kurulu/açık olmalı."
                android.speech.SpeechRecognizer.ERROR_NETWORK, android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "İnternet bağlantısı gerekiyor."
                android.speech.SpeechRecognizer.ERROR_NO_MATCH, android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "Duyulamadı, tekrar deneyin."
                else -> "Duyulamadı (kod $code), tekrar deneyin."
            }
        }
        r.once()
        rec = r
    }

    private fun open(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
    }
}
