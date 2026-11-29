package com.sesliasistan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsManager

/** Komutu gerçek Android eylemine çevirir ve yürütür. */
object Executor {

    fun phoneIntl(phone: String, cc: String): String {
        val raw = phone.trim()
        val digits = raw.replace(Regex("\\D"), "")
        if (digits.isEmpty()) return ""
        if (raw.startsWith("+")) return digits
        if (digits.startsWith("00")) return digits.substring(2)
        if (digits.length == 11 && digits.startsWith("0")) return cc + digits.substring(1)
        if (digits.length == 10) return cc + digits
        return digits
    }

    fun dialable(phone: String, cc: String): String {
        val digits = phone.replace(Regex("\\D"), "")
        if (digits.length < 10) return digits
        return "+" + phoneIntl(phone, cc)
    }

    /** Riskli komutlar (arama/mesaj) için onay metni. */
    fun confirmText(cmd: Command): String = when (cmd) {
        is Command.Call -> "${cmd.contact?.name ?: cmd.number} aransın mı?"
        is Command.Message -> "${cmd.contact?.name} için mesaj: “${cmd.body}”. Göndereyim mi?"
        is Command.OpenApp -> "${cmd.app?.label} açılsın mı?"
        else -> "Devam edeyim mi?"
    }

    data class Outcome(val say: String, val ok: Boolean)

    fun run(ctx: Context, cmd: Command, store: Store): Outcome {
        val cc = store.countryCode
        return when (cmd) {
            is Command.Call -> {
                val phone = cmd.number ?: cmd.contact?.phone
                val who = cmd.contact?.name ?: cmd.number
                if (phone.isNullOrBlank()) return Outcome("${who ?: "Bu kişi"} için numara yok.", false)
                if (cmd.channel == "whatsapp") {
                    open(ctx, Uri.parse("https://wa.me/${phoneIntl(phone, cc)}"))
                    Outcome("WhatsApp'ta $who açılıyor, arama tuşuna basın.", true)
                } else {
                    val call = Intent(Intent.ACTION_CALL, Uri.parse("tel:" + dialable(phone, cc)))
                    call.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try { ctx.startActivity(call); Outcome("$who aranıyor.", true) }
                    catch (e: SecurityException) {
                        open(ctx, Uri.parse("tel:" + dialable(phone, cc)))
                        Outcome("$who için arama ekranı açıldı.", true)
                    }
                }
            }
            is Command.Message -> {
                val c = cmd.contact ?: return Outcome("Kişi bulunamadı.", false)
                if (c.phone.isBlank()) return Outcome("${c.name} için numara yok.", false)
                val intl = phoneIntl(c.phone, cc)
                if (cmd.channel == "whatsapp") {
                    open(ctx, Uri.parse("https://wa.me/$intl?text=" + Uri.encode(cmd.body)))
                    Outcome("${c.name} için WhatsApp mesajı hazır, gönder tuşuna basın.", true)
                } else {
                    try {
                        val sms = SmsManager.getDefault()
                        val parts = sms.divideMessage(cmd.body)
                        sms.sendMultipartTextMessage(dialable(c.phone, cc), null, parts, null, null)
                        Outcome("${c.name} kişisine mesaj gönderildi.", true)
                    } catch (e: Exception) {
                        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + dialable(c.phone, cc)))
                        i.putExtra("sms_body", cmd.body)
                        open2(ctx, i)
                        Outcome("${c.name} için mesaj hazır, gönder tuşuna basın.", true)
                    }
                }
            }
            is Command.OpenApp -> {
                val app = cmd.app ?: return Outcome("“${cmd.name}” adlı uygulamayı bulamadım.", false)
                val li = Device.launchIntentFor(ctx, app.pkg)
                if (li != null) { li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(li); Outcome("${app.label} açılıyor.", true) }
                else Outcome("${app.label} açılamadı.", false)
            }
            is Command.Search -> {
                val url = when (cmd.platform) {
                    "youtube" -> "https://www.youtube.com/results?search_query=" + Uri.encode(cmd.query)
                    "maps" -> "geo:0,0?q=" + Uri.encode(cmd.query)
                    else -> "https://www.google.com/search?q=" + Uri.encode(cmd.query)
                }
                open(ctx, Uri.parse(url))
                Outcome("Aranıyor: ${cmd.query}.", true)
            }
            else -> Outcome("Bu komut için yapılacak bir işlem yok.", false)
        }
    }

    private fun open(ctx: Context, uri: Uri) {
        val i = Intent(Intent.ACTION_VIEW, uri); open2(ctx, i)
    }
    private fun open2(ctx: Context, i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (_: Exception) {}
    }
}
