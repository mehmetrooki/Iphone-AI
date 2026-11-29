package com.sesliasistan.app

/**
 * Kişiye uyarlanabilen bulanık eşleştirme. Peltek konuşmada sık görülen ses karışmaları
 * (s->t/f, z->d, r->l/y ...) varsayılan olarak "ucuz" sayılır; ses eğitiminde öğrenilenler
 * (profile.pairs) daha da ucuzlar.
 */
object Fuzzy {
    private val PRIOR_PAIRS = listOf(
        "s-t", "s-f", "z-d", "s-z", "r-l", "r-y", "r-g", "j-z", "c-s", "c-j",
        "g-k", "b-p", "d-t", "c-t", "j-s"
    )
    private val PRIORS: Set<String> = buildSet {
        for (p in PRIOR_PAIRS) {
            val (a, b) = p.split("-")
            add("$a>$b"); add("$b>$a")
        }
    }

    private fun learnedCost(n: Int): Double = if (n >= 3) 0.1 else 0.25

    /** Duyulan `h` harfinin aslında `t` olma maliyeti. */
    fun subCost(h: Char, t: Char, pairs: Map<String, Int>): Double {
        if (h == t) return 0.0
        val n = pairs["$h>$t"]
        if (n != null) return learnedCost(n)
        return if (PRIORS.contains("$h>$t")) 0.5 else 1.0
    }

    private fun gapCost(key: String, pairs: Map<String, Int>): Double =
        if (pairs.containsKey(key)) 0.4 else 1.0

    /** Duyulan metin ile hedef arasındaki ağırlıklı düzenleme mesafesi. */
    fun distance(heard: String, target: String, pairs: Map<String, Int>): Double {
        val n = heard.length
        val m = target.length
        if (n == 0) return m.toDouble()
        if (m == 0) return n.toDouble()
        var prev = DoubleArray(m + 1)
        var cur = DoubleArray(m + 1)
        prev[0] = 0.0
        for (j in 1..m) prev[j] = prev[j - 1] + gapCost(">" + target[j - 1], pairs)
        for (i in 1..n) {
            val h = heard[i - 1]
            cur[0] = prev[0] + gapCost(h + ">", pairs)
            for (j in 1..m) {
                val t = target[j - 1]
                val sub = prev[j - 1] + subCost(h, t, pairs)
                val del = prev[j] + gapCost(h + ">", pairs)
                val ins = cur[j - 1] + gapCost(">" + t, pairs)
                cur[j] = minOf(sub, del, ins)
            }
            val tmp = prev; prev = cur; cur = tmp
        }
        return prev[m]
    }

    /** Hedef uzunluğuna göre kabul edilebilir en büyük mesafe (isimler / uygulamalar). */
    fun maxDist(len: Int): Double = when {
        len <= 3 -> 0.5
        len <= 5 -> 1.0
        len <= 8 -> 1.5
        else -> 2.5
    }

    /** Komut kelimeleri için daha sıkı eşik. */
    fun kwMaxDist(len: Int): Double = when {
        len <= 3 -> 0.5
        len <= 5 -> 0.75
        len <= 8 -> 1.5
        else -> 2.5
    }
}
