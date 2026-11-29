package com.sesliasistan.app

import java.util.Locale

/** Türkçe metin yardımcıları: küçük harfe çevirme, aksan katlama, kelimelere ayırma. */
object TR {
    val LOCALE: Locale = Locale("tr", "TR")

    private val FOLD = mapOf(
        'ç' to 'c', 'ğ' to 'g', 'ı' to 'i', 'ö' to 'o', 'ş' to 's', 'ü' to 'u',
        'â' to 'a', 'î' to 'i', 'û' to 'u'
    )

    fun lower(s: String): String =
        s.lowercase(LOCALE).replace("̇", "")

    /** Küçük harf + Türkçe karakterleri ASCII karşılığına indirger (eşleştirme için). */
    fun fold(s: String): String {
        val sb = StringBuilder()
        for (c in lower(s)) sb.append(FOLD[c] ?: c)
        return sb.toString()
    }

    fun capitalize(s: String): String {
        val t = s.trim()
        if (t.isEmpty()) return t
        return t.substring(0, 1).uppercase(LOCALE) + t.substring(1)
    }
}

/**
 * Bir kelimenin çözümlenmiş hali.
 *  raw    : özgün yazım
 *  key    : katlanmış, noktalama ve kesme işareti yok (eşleştirme anahtarı)
 *  stem   : kesme işaretinden önceki kısım (katlanmış)
 *  suffix : kesme işaretinden sonraki kısım (katlanmış)
 */
data class Token(val raw: String, val key: String, val stem: String, val suffix: String)

object Tokenizer {
    private val APOS = Regex("[’‘`´]")
    private val PUNCT_EDGE = Regex("^[^\\p{L}\\p{N}+]+|[^\\p{L}\\p{N}]+$")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}'+]")

    fun tokenize(text: String?): List<Token> {
        val out = ArrayList<Token>()
        if (text == null) return out
        for (partRaw in text.trim().split(Regex("\\s+"))) {
            if (partRaw.isEmpty()) continue
            val part = APOS.replace(partRaw, "'")
            val clean = TR.lower(part).let { NON_WORD.replace(it, "") }.trim('\'')
            if (clean.isEmpty()) continue
            val folded = TR.fold(clean)
            val i = folded.indexOf('\'')
            val key = folded.replace("'", "")
            val stem = if (i >= 0) folded.substring(0, i) else folded
            val suffix = if (i >= 0) folded.substring(i + 1).replace("'", "") else ""
            val raw = PUNCT_EDGE.replace(part, "")
            out.add(Token(raw = raw, key = key, stem = stem, suffix = suffix))
        }
        return out
    }
}
