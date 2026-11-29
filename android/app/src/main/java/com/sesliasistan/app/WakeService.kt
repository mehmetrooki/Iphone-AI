package com.sesliasistan.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Arka planda "Loki" uyandırma kelimesini dinleyen ön plan (foreground) servisi.
 * Ekran kapalıyken de çalışır; Android ön plan servislerine bunu açıkça izin verir.
 * Kelime duyulunca uygulamayı öne getirip komutu işletir.
 */
class WakeService : Service() {
    private lateinit var store: Store
    private var rec: Recognizer? = null
    private var speaker: Speaker? = null
    private lateinit var profile: VoiceProfile
    private val main = Handler(Looper.getMainLooper())
    private var awaiting = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        profile = store.loadProfile()
        speaker = Speaker(this)
        startForeground(NOTIF_ID, buildNotification())
        startRec()
    }

    private fun startRec() {
        if (!Recognizer.available(this)) { stopSelf(); return }
        val r = Recognizer(this)
        r.onResult = { alts -> if (alts.isNotEmpty()) onHeard(alts[0]) }
        r.continuous()
        rec = r
    }

    private fun onHeard(text: String) {
        if (awaiting) {
            awaiting = false
            trigger(text)
            return
        }
        val cmd = Nlu.detectWake(text, profile.pairs, store.wakeWord) ?: return
        if (cmd.isNotBlank()) {
            trigger(cmd)
        } else {
            awaiting = true
            speaker?.speak("Efendim?")
            main.postDelayed({ awaiting = false }, 9000)
        }
    }

    private fun trigger(command: String) {
        // Mikrofon çakışmasını önlemek için dinlemeyi kısa süre duraklat.
        rec?.stop()
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (command.isNotBlank()) i.putExtra(EXTRA_CMD, command) else i.putExtra(EXTRA_LISTEN, true)
        try { startActivity(i) } catch (_: Exception) {}
        main.postDelayed({ rec?.continuous() }, 12000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        rec?.destroy()
        speaker?.shutdown()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "Sesli Asistan dinliyor", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            mgr.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle("Sesli Asistan")
            .setContentText("“${store.wakeWord}” demenizi bekliyorum")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL = "wake"
        const val NOTIF_ID = 42
        const val EXTRA_CMD = "cmd"
        const val EXTRA_LISTEN = "listen"

        fun start(ctx: Context) {
            val i = Intent(ctx, WakeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, WakeService::class.java)) }
    }
}
