package com.sesliasistan.app

import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

/** Cihaz rehberini ve yüklü uygulamaları okur. */
object Device {
    fun readContacts(ctx: Context): List<Contact> {
        val out = LinkedHashMap<String, Contact>()
        try {
            val cur = ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ), null, null, null
            ) ?: return emptyList()
            cur.use {
                val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (it.moveToNext()) {
                    val name = if (nameIdx >= 0) it.getString(nameIdx) else null
                    val num = if (numIdx >= 0) it.getString(numIdx) else null
                    if (name.isNullOrBlank() || num.isNullOrBlank()) continue
                    val key = name.lowercase(TR.LOCALE)
                    if (!out.containsKey(key)) out[key] = Contact(name.trim(), num.replace(" ", ""))
                }
            }
        } catch (_: Exception) {
        }
        return out.values.toList()
    }

    /** Kullanıcının başlatabileceği (launcher'da görünen) uygulamalar. */
    fun readApps(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
        intent.addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val out = ArrayList<AppInfo>()
        val seen = HashSet<String>()
        try {
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo.packageName
                if (!seen.add(pkg)) continue
                val label = ri.loadLabel(pm).toString()
                out.add(AppInfo(pkg, label))
            }
        } catch (_: Exception) {
        }
        out.sortBy { it.label.lowercase(TR.LOCALE) }
        return out
    }

    fun launchIntentFor(ctx: Context, pkg: String): android.content.Intent? =
        ctx.packageManager.getLaunchIntentForPackage(pkg)
}
