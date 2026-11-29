package com.sesliasistan.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Seçilen uygulamaların (ve istenirse yalnızca seçilen kişilerin) bildirimlerini sesli okur.
 * iOS'ta imkânsız olan özellik budur; Android izin verdiği için çalışır.
 * Kullanıcı: Ayarlar > Bildirim Erişimi'nden bu servise izin vermelidir.
 */
class NotificationReaderService : NotificationListenerService() {
    private var speaker: Speaker? = null
    private lateinit var store: Store
    private val recent = HashMap<String, Long>()

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        speaker = Speaker(this)
    }

    override fun onDestroy() {
        speaker?.shutdown()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try { handle(sbn) } catch (_: Exception) {}
    }

    private fun handle(sbn: StatusBarNotification) {
        if (!store.notifyEnabled) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (!store.notifyApps.contains(pkg)) return

        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = n.extras ?: return
        val title = (extras.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString().trim()
        var text = (extras.getCharSequence(Notification.EXTRA_TEXT) ?: "").toString().trim()
        if (text.isBlank()) {
            text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: "").toString().trim()
        }
        if (text.isBlank() && title.isBlank()) return

        // Kişi süzgeci: liste doluysa yalnızca adı eşleşen gönderenler okunur.
        val filter = store.notifyContacts
        if (filter.isNotEmpty()) {
            val t = TR.fold(title)
            val match = filter.any { t.contains(TR.fold(it)) }
            if (!match) return
        }

        // Aynı bildirimi kısa sürede tekrar okuma.
        val keySig = pkg + "|" + title + "|" + text
        val now = System.currentTimeMillis()
        val prev = recent[keySig]
        if (prev != null && now - prev < 8000) return
        recent[keySig] = now
        if (recent.size > 40) recent.entries.removeAll { now - it.value > 60000 }

        val appLabel = appLabel(pkg)
        val spoken = when {
            title.isNotBlank() && text.isNotBlank() -> "$appLabel. $title: $text"
            title.isNotBlank() -> "$appLabel: $title"
            else -> "$appLabel: $text"
        }
        speaker?.speak(spoken)
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { "Bildirim" }
}
