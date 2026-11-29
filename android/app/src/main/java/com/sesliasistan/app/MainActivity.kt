package com.sesliasistan.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : android.app.Activity() {

    private lateinit var store: Store
    private lateinit var profile: VoiceProfile
    private var contacts: List<Contact> = emptyList()
    private var apps: List<AppInfo> = emptyList()

    private lateinit var statusView: TextView
    private lateinit var chat: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var orb: OrbView
    private lateinit var wakeBtn: TextView
    private lateinit var confirmBar: LinearLayout
    private lateinit var input: EditText

    private var rec: Recognizer? = null
    private var speaker: Speaker? = null
    private var listening = false

    // Sohbet durumu
    private sealed class Pending {
        data class Confirm(val cmd: Command) : Pending()
        data class Body(val contact: Contact, val channel: String) : Pending()
        data class ForContact(val forMessage: Boolean, val channel: String, val body: String) : Pending()
    }
    private var pending: Pending? = null
    private val chatHistory = ArrayList<Pair<String, String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        // Çökmeleri kaydet, sonraki açılışta göster (teşhis için).
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
                store.lastCrash = sw.toString().take(1500)
            } catch (_: Exception) {}
            prev?.uncaughtException(t, e)
        }
        profile = store.loadProfile()
        speaker = Speaker(this)
        buildUi()
        requestCorePermissions()
        reloadData()
        val crash = store.lastCrash
        if (crash.isNotBlank()) {
            store.lastCrash = ""
            bubble("⚠ Önceki çökme kaydı:\n" + crash.lineSequence().take(6).joinToString("\n"), false)
        }
        botSay("Merhaba (sürüm 1.0.8). Konuşmak için küreye dokunun ya da “${store.wakeWord}” diyerek çağırın.")
        handleLaunchIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        reloadData()
        wakeBtn.text = if (store.wakeEnabled) "●  “${store.wakeWord}” dinleniyor — kapat" else "◇  “${store.wakeWord}” ile çağır"
        setMode(0)
    }

    override fun onDestroy() {
        rec?.destroy(); speaker?.shutdown()
        super.onDestroy()
    }

    private var pendingLaunchCmd: String? = null

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val cmd = intent.getStringExtra(WakeService.EXTRA_CMD)
        if (!cmd.isNullOrBlank()) {
            intent.removeExtra(WakeService.EXTRA_CMD)
            reloadData()
            // Rehber izni henüz yoksa, önce iste ve komutu izin sonrası işle.
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                pendingLaunchCmd = cmd
                requestCorePermissions()
            } else {
                handleFromWake(cmd)
            }
        } else if (intent.getBooleanExtra(WakeService.EXTRA_LISTEN, false)) {
            intent.removeExtra(WakeService.EXTRA_LISTEN); startListening()
        }
    }

    /** Wake ile gelen komutu işler; bir soru/onay oluşursa sesle yanıt verebilmek için dinlemeye geçer. */
    private fun handleFromWake(cmd: String) {
        handle(cmd)
        if (pending != null && !listening) startListening()
    }

    private fun reloadData() {
        contacts = ArrayList<Contact>().apply {
            addAll(store.manualContacts())
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                addAll(Device.readContacts(this@MainActivity))
            }
        }
        apps = Device.readApps(this)
    }

    // ---- UI ----
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun flat(w: Int, wt: Float) = LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT, wt)

    private fun pillButton(label: String, primary: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 15f; gravity = Gravity.CENTER
        setTextColor(if (primary) Ui.BG0 else Ui.INK)
        typeface = Typeface.DEFAULT_BOLD
        background = if (primary) Ui.primaryButton(this@MainActivity) else Ui.pill(this@MainActivity, Ui.PANEL, Ui.PANEL_BORDER)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setOnClickListener { onClick() }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.screenBackground()
            setPadding(dp(18), dp(22), dp(18), dp(12))
        }
        val title = TextView(this).apply {
            text = "J A R V I S"; textSize = 22f; setTextColor(Ui.INK)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.28f
        }
        statusView = TextView(this).apply {
            text = "HAZIR"; setTextColor(Ui.ACCENT); textSize = 12f
            typeface = Typeface.MONOSPACE; letterSpacing = 0.18f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
        chatScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(8))
        }
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chatScroll.addView(chat)

        confirmBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; visibility = View.GONE
            setPadding(0, dp(4), 0, dp(4))
        }

        orb = OrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(150), dp(150)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(6) }
            setOnClickListener { if (listening) stopListening() else startListening() }
        }

        wakeBtn = pillButton("◇  “${store.wakeWord}” ile çağır", false) { toggleWake() }
            .apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) } }

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        input = EditText(this).apply {
            hint = "ya da buraya yazın"; setTextColor(Ui.INK); setHintTextColor(Ui.MUTED)
            background = Ui.pill(this@MainActivity, Ui.PANEL, Ui.PANEL_BORDER, 22f)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = flat(0, 1f)
        }
        val sendBtn = pillButton("➤", true) {
            val t = input.text.toString().trim()
            if (t.isNotEmpty()) { input.setText(""); handle(t) }
        }.apply { layoutParams = flat(dp(56), 0f).apply { leftMargin = dp(8) } }
        inputRow.addView(input); inputRow.addView(sendBtn)

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        val settingsBtn = pillButton("⚙  Ayarlar", false) { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
            .apply { layoutParams = flat(0, 1f).apply { rightMargin = dp(8) } }
        val notifBtn = pillButton("🔔  Bildirim izni", false) { openNotificationAccess() }
            .apply { layoutParams = flat(0, 1f) }
        toolbar.addView(settingsBtn); toolbar.addView(notifBtn)

        root.addView(title)
        root.addView(orb)
        root.addView(statusView)
        root.addView(chatScroll)
        root.addView(confirmBar)
        root.addView(wakeBtn)
        root.addView(inputRow)
        root.addView(toolbar)
        setContentView(root)
    }

    private fun bubble(text: String, user: Boolean) {
        val tv = TextView(this).apply {
            this.text = text; textSize = 16f
            setTextColor(if (user) Ui.BG0 else Ui.INK)
            background = Ui.bubble(this@MainActivity, user)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            if (user) setTypeface(typeface, Typeface.BOLD)
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(7)
        lp.leftMargin = dp(4); lp.rightMargin = dp(4)
        lp.gravity = if (user) Gravity.END else Gravity.START
        tv.layoutParams = lp
        chat.addView(tv)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun userSay(text: String) = bubble(text, true)
    private fun botSay(text: String) {
        bubble(text, false)
        if (store.ttsOn) { setMode(3); speaker?.speak(text) }
        uiHandler.removeCallbacks(idleReset)
        uiHandler.postDelayed(idleReset, (1200 + text.length * 55).toLong())
    }

    /** 0 boşta, 1 dinliyor, 2 düşünüyor, 3 konuşuyor. */
    private fun setMode(mode: Int) {
        orb.state = mode
        statusView.text = when (mode) {
            1 -> "DİNLİYORUM"
            2 -> "DÜŞÜNÜYORUM"
            3 -> "KONUŞUYORUM"
            else -> if (store.wakeEnabled) "“${store.wakeWord.uppercase(TR.LOCALE)}” BEKLENİYOR" else "HAZIR"
        }
    }
    private fun setStatus(s: String) { statusView.text = s }

    // ---- konuşma ----
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val idleReset = Runnable { if (!listening) setMode(0) }

    private fun startListening() {
        if (listening) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestCorePermissions(); return
        }
        if (useIntentStt || !Recognizer.available(this)) { startSpeechIntent(); return }
        listening = true
        uiHandler.removeCallbacks(idleReset)
        speaker?.stop()
        setMode(1)
        val r = Recognizer(this)
        r.onRms = { orb.setLevel(((it + 2f) / 12f)) }
        r.onPartial = { if (it.isNotBlank()) statusView.text = "“$it”" }
        r.onResult = { alts -> listening = false; orb.setLevel(0f); if (alts.isNotEmpty()) handle(alts[0]) else { setMode(0); botSay("Sizi duyamadım, tekrar deneyin.") } }
        r.onError = { code -> listening = false; orb.setLevel(0f); setMode(0); onRecError(code) }
        r.once()
        rec = r
    }

    // Doğrudan tanıyıcı cihazda çalışmazsa, sistemin konuşma penceresine geçeriz.
    private val reqSpeech = 77
    private var useIntentStt = false

    private fun startSpeechIntent() {
        try {
            val i = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Konuşun")
            setMode(1)
            startActivityForResult(i, reqSpeech)
        } catch (e: Exception) {
            setMode(0)
            botSay("Cihazınızda konuşmayı yazıya çeviren bir servis yok. Lütfen Play Store’dan “Google” ve “Speech Services by Google” kurun.")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqSpeech) {
            setMode(0)
            if (resultCode == RESULT_OK && data != null) {
                val r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                if (!r.isNullOrEmpty()) handle(r[0])
            }
        }
    }

    private fun onRecError(code: Int) {
        if (code == android.speech.SpeechRecognizer.ERROR_CLIENT && !useIntentStt) {
            useIntentStt = true
            botSay("Doğrudan ses tanıma çalışmadı; konuşma penceresine geçiyorum.")
            startSpeechIntent()
            return
        }
        val msg = when (code) {
            android.speech.SpeechRecognizer.ERROR_NO_MATCH,
            android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Sizi duyamadım, tekrar deneyin."
            android.speech.SpeechRecognizer.ERROR_NETWORK,
            android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Ses tanıma için internet bağlantısı gerekiyor."
            android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon izni yok. Ayarlar’dan izin verin."
            android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Tanıyıcı meşgul, bir saniye sonra tekrar dokunun."
            android.speech.SpeechRecognizer.ERROR_CLIENT -> "Ses tanıma başlatılamadı. Telefonda Google uygulaması/konuşma hizmeti kurulu ve açık olmalı; Xiaomi’de engellenmiş olabilir."
            else -> "Ses tanıma hatası (kod $code)."
        }
        botSay(msg)
    }

    private fun stopListening() { rec?.stop(); listening = false; orb.setLevel(0f); setMode(0) }

    private fun toggleWake() {
        if (store.wakeEnabled) {
            store.wakeEnabled = false
            WakeService.stop(this)
            wakeBtn.text = "◇  “${store.wakeWord}” ile çağır"
            setMode(0)
        } else {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestCorePermissions(); return
            }
            store.wakeEnabled = true
            WakeService.start(this)
            wakeBtn.text = "●  “${store.wakeWord}” dinleniyor — kapat"
            botSay("Tamam. Artık “${store.wakeWord}” diyerek beni çağırabilirsiniz. Uygulama arka planda açık kalmalı.")
        }
    }

    // ---- sohbet akışı ----
    private fun handle(text: String) {
        userSay(text)
        clearConfirmBar()
        try {
            val p = pending
            if (p != null) { pending = null; answerPending(p, text); return }
            proceed(Nlu.parse(text, contacts, apps, profile.pairs), text)
        } catch (e: Exception) {
            botSay("Bir sorun oluştu: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    private fun answerPending(p: Pending, text: String) {
        val yn = Nlu.yesNo(text, profile.pairs)
        if (yn == "no") { botSay("İptal edildi."); return }
        when (p) {
            is Pending.Confirm -> if (yn == "yes") runAndSay(p.cmd) else proceed(Nlu.parse(text, contacts, apps, profile.pairs), text)
            is Pending.Body -> runAndSay(Command.Message(p.contact, TR.capitalize(text), p.channel, true))
            is Pending.ForContact -> {
                val (c, exact) = Nlu.findContactByText(text, contacts, profile.pairs)
                if (c == null) { botSay("“$text” kişilerde bulunamadı. Tekrar söyleyin ya da iptal deyin."); pending = p }
                else if (p.forMessage) proceed(Command.Message(c, p.body, p.channel, exact), text)
                else proceed(Command.Call(c, null, false, p.channel, exact), text)
            }
        }
    }

    private fun proceed(cmd: Command, original: String) {
        when (cmd) {
            is Command.None -> {}
            is Command.Time -> botSay("Saat " + android.text.format.DateFormat.format("HH:mm", java.util.Date()) + ".")
            is Command.DateCmd -> botSay(java.text.SimpleDateFormat("d MMMM yyyy, EEEE", TR.LOCALE).format(java.util.Date()) + ".")
            is Command.Help -> botSay("Örnekler: “Annemi ara”. “Ayşe'ye mesaj gönder yarın geliyorum”. “Instagram'ı aç”. “Yarın hava nasıl”.")
            is Command.Cancel -> botSay("Tamam.")
            is Command.Question -> askGemini(cmd.text)
            is Command.Unknown -> if (aiReady()) askGemini(original) else botSay("Bunu anlayamadım. “Yardım” diyebilirsiniz.")
            is Command.Call -> {
                if (cmd.contact == null && cmd.number == null) {
                    if (contacts.isEmpty()) { botSay("Kişi bulunamadı. Rehber iznini verin ya da Ayarlar'dan kişi ekleyin."); return }
                    pending = Pending.ForContact(false, cmd.channel, ""); botSay("Kimi arayayım?"); return
                }
                maybeConfirm(cmd, risky = true)
            }
            is Command.Message -> {
                if (cmd.contact == null) {
                    if (contacts.isEmpty()) { botSay("Kişi bulunamadı. Rehber iznini verin ya da Ayarlar'dan kişi ekleyin."); return }
                    pending = Pending.ForContact(true, cmd.channel, cmd.body); botSay("Kime göndereyim?"); return
                }
                if (cmd.body.isBlank()) { pending = Pending.Body(cmd.contact, cmd.channel); botSay("${cmd.contact.name} için ne yazayım?"); return }
                maybeConfirm(cmd, risky = true)
            }
            is Command.OpenApp -> {
                if (cmd.app == null) { botSay("“${cmd.name}” adlı uygulamayı bulamadım."); return }
                maybeConfirm(cmd, risky = false)
            }
            is Command.Search -> runAndSay(cmd)
        }
    }

    private fun maybeConfirm(cmd: Command, risky: Boolean) {
        val exact = when (cmd) {
            is Command.Call -> cmd.exact; is Command.Message -> cmd.exact; is Command.OpenApp -> cmd.exact; else -> true
        }
        val needConfirm = (!exact && (risky || cmd is Command.OpenApp)) || (risky && store.confirmAlways)
        if (needConfirm) {
            pending = Pending.Confirm(cmd)
            showConfirmBar(cmd)
            botSay(Executor.confirmText(cmd))
        } else runAndSay(cmd)
    }

    private fun runAndSay(cmd: Command) {
        val out = Executor.run(this, cmd, store)
        botSay(out.say)
    }

    private fun showConfirmBar(cmd: Command) {
        confirmBar.removeAllViews()
        val yes = pillButton("Evet", true) { clearConfirmBar(); pending = null; runAndSay(cmd) }
            .apply { layoutParams = flat(0, 1f).apply { rightMargin = dp(8) } }
        val no = pillButton("Hayır", false) { clearConfirmBar(); pending = null; botSay("İptal edildi.") }
            .apply { layoutParams = flat(0, 1f) }
        confirmBar.addView(yes); confirmBar.addView(no); confirmBar.visibility = View.VISIBLE
    }
    private fun clearConfirmBar() { confirmBar.removeAllViews(); confirmBar.visibility = View.GONE }

    private fun aiReady() = store.aiOn && store.geminiKey.isNotBlank()

    private fun askGemini(question: String) {
        if (!aiReady()) { botSay("Akıllı yanıt için Ayarlar'dan ücretsiz Gemini anahtarı ekleyin."); return }
        uiHandler.removeCallbacks(idleReset)
        setMode(2)
        chatHistory.add(Pair("user", question))
        while (chatHistory.size > 8) chatHistory.removeAt(0)
        Thread {
            val res = Gemini.ask(store.geminiKey, store.geminiModel.ifBlank { null }, ArrayList(chatHistory))
            runOnUiThread {
                if (res.error != null) { if (chatHistory.isNotEmpty()) chatHistory.removeAt(chatHistory.size - 1); botSay(res.error) }
                else {
                    if (res.model != null && res.model != store.geminiModel) store.geminiModel = res.model
                    chatHistory.add(Pair("assistant", res.text ?: ""))
                    botSay(res.text ?: "")
                }
            }
        }.start()
    }

    // ---- izinler ----
    private fun requestCorePermissions() {
        val want = arrayListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CONTACTS
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            want.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = want.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        reloadData()
        val cmd = pendingLaunchCmd
        if (cmd != null) { pendingLaunchCmd = null; handleFromWake(cmd) }
    }

    private fun openNotificationAccess() {
        botSay("Açılan ekranda “Sesli Asistan”ı bulup bildirim erişimine izin verin. Sonra Ayarlar'dan hangi uygulamaların okunacağını seçin.")
        try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {}
    }
}
