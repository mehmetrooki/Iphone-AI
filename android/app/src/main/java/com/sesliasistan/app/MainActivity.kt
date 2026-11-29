package com.sesliasistan.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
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
    private lateinit var micBtn: Button
    private lateinit var wakeBtn: Button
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
        profile = store.loadProfile()
        speaker = Speaker(this)
        buildUi()
        requestCorePermissions()
        reloadData()
        botSay("Merhaba. Konuşmak için mikrofona dokunun ya da “${store.wakeWord}” diyerek çağırın.")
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
        wakeBtn.text = if (store.wakeEnabled) "🟢 “${store.wakeWord}” dinleniyor — kapat" else "👂 “${store.wakeWord}” ile çağır"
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

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f1720"))
            setPadding(dp(16), dp(24), dp(16), dp(12))
        }
        val title = TextView(this).apply {
            text = "Sesli Asistan"; textSize = 24f; setTextColor(Color.WHITE)
        }
        statusView = TextView(this).apply {
            text = "Hazır"; setTextColor(Color.parseColor("#9fb0c0")); textSize = 14f
        }
        chatScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
        chatScroll.addView(chat)

        confirmBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }

        micBtn = Button(this).apply {
            text = "🎤 Konuş"; textSize = 18f
            setOnClickListener { if (listening) stopListening() else startListening() }
        }
        wakeBtn = Button(this).apply {
            text = "👂 “${store.wakeWord}” ile çağır"
            setOnClickListener { toggleWake() }
        }
        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        input = EditText(this).apply {
            hint = "Ya da buraya yazın"; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#9fb0c0"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sendBtn = Button(this).apply {
            text = "Gönder"
            setOnClickListener {
                val t = input.text.toString().trim()
                if (t.isNotEmpty()) { input.setText(""); handle(t) }
            }
        }
        inputRow.addView(input); inputRow.addView(sendBtn)

        val toolbar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val settingsBtn = Button(this).apply {
            text = "Ayarlar"; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        val notifBtn = Button(this).apply {
            text = "Bildirim izni"; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { openNotificationAccess() }
        }
        toolbar.addView(settingsBtn); toolbar.addView(notifBtn)

        root.addView(title)
        root.addView(statusView)
        root.addView(chatScroll)
        root.addView(confirmBar)
        root.addView(wakeBtn)
        root.addView(micBtn)
        root.addView(inputRow)
        root.addView(toolbar)
        setContentView(root)
    }

    private fun bubble(text: String, user: Boolean) {
        val tv = TextView(this).apply {
            this.text = text; textSize = 16f
            setTextColor(if (user) Color.parseColor("#062a26") else Color.WHITE)
            setBackgroundColor(if (user) Color.parseColor("#2dd4bf") else Color.parseColor("#18222e"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(6)
        lp.gravity = if (user) Gravity.END else Gravity.START
        tv.layoutParams = lp
        chat.addView(tv)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun userSay(text: String) = bubble(text, true)
    private fun botSay(text: String) {
        bubble(text, false)
        if (store.ttsOn) speaker?.speak(text)
    }

    private fun setStatus(s: String) { statusView.text = s }

    // ---- konuşma ----
    private fun startListening() {
        if (listening) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestCorePermissions(); return
        }
        if (!Recognizer.available(this)) { botSay("Bu cihazda ses tanıma yok. Lütfen yazarak kullanın."); return }
        listening = true
        setStatus("Dinliyorum…")
        speaker?.stop()
        val r = Recognizer(this)
        r.onPartial = { setStatus("…$it") }
        r.onResult = { alts -> listening = false; setStatus("Hazır"); if (alts.isNotEmpty()) handle(alts[0]) }
        r.onError = { listening = false; setStatus("Hazır") }
        r.once()
        rec = r
    }

    private fun stopListening() { rec?.stop(); listening = false; setStatus("Hazır") }

    private fun toggleWake() {
        if (store.wakeEnabled) {
            store.wakeEnabled = false
            WakeService.stop(this)
            wakeBtn.text = "👂 “${store.wakeWord}” ile çağır"
        } else {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestCorePermissions(); return
            }
            store.wakeEnabled = true
            WakeService.start(this)
            wakeBtn.text = "🟢 “${store.wakeWord}” dinleniyor — kapat"
            botSay("Tamam. Artık “${store.wakeWord}” diyerek beni çağırabilirsiniz. Uygulama arka planda açık kalmalı.")
        }
    }

    // ---- sohbet akışı ----
    private fun handle(text: String) {
        userSay(text)
        clearConfirmBar()
        val p = pending
        if (p != null) { pending = null; answerPending(p, text); return }
        proceed(Nlu.parse(text, contacts, apps, profile.pairs), text)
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
        val yes = Button(this).apply { text = "Evet"; setOnClickListener { clearConfirmBar(); pending = null; runAndSay(cmd) } }
        val no = Button(this).apply { text = "Hayır"; setOnClickListener { clearConfirmBar(); pending = null; botSay("İptal edildi.") } }
        confirmBar.addView(yes); confirmBar.addView(no); confirmBar.visibility = View.VISIBLE
    }
    private fun clearConfirmBar() { confirmBar.removeAllViews(); confirmBar.visibility = View.GONE }

    private fun aiReady() = store.aiOn && store.geminiKey.isNotBlank()

    private fun askGemini(question: String) {
        if (!aiReady()) { botSay("Akıllı yanıt için Ayarlar'dan ücretsiz Gemini anahtarı ekleyin."); return }
        setStatus("Düşünüyorum…")
        chatHistory.add(Pair("user", question))
        while (chatHistory.size > 8) chatHistory.removeAt(0)
        Thread {
            val res = Gemini.ask(store.geminiKey, store.geminiModel.ifBlank { null }, ArrayList(chatHistory))
            runOnUiThread {
                setStatus("Hazır")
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
