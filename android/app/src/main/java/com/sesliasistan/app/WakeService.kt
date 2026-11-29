package com.sesliasistan.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Arka planda "Loki" uyandırma kelimesini dinleyen ön plan (foreground) servisi.
 *
 * Döngüyü ve bip seslerini önlemek için: sessizken yalnızca hafif bir ses-seviyesi dinleyici (VAD)
 * çalışır — konuşma tanıma başlatılmaz. Kullanıcı KONUŞMAYA BAŞLAYINCA tanıma bir kez devreye girer,
 * kullanıcı susunca cümleyi tamamlayıp komutu işler, sonra tekrar sessiz dinlemeye döner.
 */
class WakeService : Service() {
    private lateinit var store: Store
    private var speaker: Speaker? = null
    private lateinit var profile: VoiceProfile
    private val main = Handler(Looper.getMainLooper())

    private var monitorThread: Thread? = null
    @Volatile private var running = false
    @Volatile private var monitoring = false
    private var rec: Recognizer? = null
    private var awaiting = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        profile = store.loadProfile()
        speaker = Speaker(this)
        startForeground(NOTIF_ID, buildNotification())
        running = true
        startMonitor()
    }

    // ---- sessiz dinleme (VAD) ----
    private fun startMonitor() {
        if (!running) return
        monitoring = true
        val t = Thread { monitorLoop() }
        t.isDaemon = true
        monitorThread = t
        t.start()
    }

    private fun monitorLoop() {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return
        val frame = maxOf(minBuf, sampleRate / 10) // ~100 ms
        var record: AudioRecord? = null
        try {
            record = AudioRecord(
                MediaRecorder.AudioSource.MIC, sampleRate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, frame * 2
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) return
            record.startRecording()
            val buf = ShortArray(frame)
            var floor = 500.0
            var hot = 0
            while (running && monitoring) {
                val n = record.read(buf, 0, buf.size)
                if (n <= 0) continue
                var sum = 0.0
                for (i in 0 until n) { val v = buf[i].toDouble(); sum += v * v }
                val rms = Math.sqrt(sum / n)
                val threshold = maxOf(floor * 2.8, 900.0)
                if (rms > threshold) {
                    hot++
                    if (hot >= 2) { // ~200 ms konuşma: tanımayı başlat
                        monitoring = false
                        break
                    }
                } else {
                    hot = 0
                    floor = floor * 0.92 + rms * 0.08 // gürültü tabanını güncelle
                }
            }
        } catch (_: Exception) {
        } finally {
            try { record?.stop() } catch (_: Exception) {}
            try { record?.release() } catch (_: Exception) {}
        }
        if (running && !monitoring) {
            // Konuşma algılandı: mikrofonu serbest bırakıp tanımaya geç.
            main.postDelayed({ startRecognitionOnce() }, 250)
        }
    }

    // ---- tek seferlik tanıma ----
    private fun startRecognitionOnce() {
        if (!running) return
        if (!Recognizer.available(this)) { stopSelf(); return }
        val r = Recognizer(this)
        r.completeSilenceMs = 1300
        r.onResult = { alts -> if (alts.isNotEmpty()) onHeard(alts[0]) }
        r.onDone = { if (running) main.postDelayed({ startMonitor() }, 400) }
        r.once()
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
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (command.isNotBlank()) i.putExtra(EXTRA_CMD, command) else i.putExtra(EXTRA_LISTEN, true)
        try { startActivity(i) } catch (_: Exception) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        running = false
        monitoring = false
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
