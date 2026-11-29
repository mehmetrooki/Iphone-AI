package com.sesliasistan.app

/** Dizi hizalama (geri izlemeli). a: duyulan, b: beklenen. Ops: (a?, b?) — biri null olabilir. */
object Align {
    data class Op<T>(val a: T?, val b: T?)

    fun <T> align(
        a: List<T>, b: List<T>,
        sub: (T, T) -> Double, del: (T) -> Double, ins: (T) -> Double
    ): List<Op<T>> {
        val n = a.size; val m = b.size
        val d = Array(n + 1) { DoubleArray(m + 1) }
        for (i in 1..n) d[i][0] = d[i - 1][0] + del(a[i - 1])
        for (j in 1..m) d[0][j] = d[0][j - 1] + ins(b[j - 1])
        for (i in 1..n) for (j in 1..m) {
            d[i][j] = minOf(
                d[i - 1][j - 1] + sub(a[i - 1], b[j - 1]),
                d[i - 1][j] + del(a[i - 1]),
                d[i][j - 1] + ins(b[j - 1])
            )
        }
        val ops = ArrayList<Op<T>>()
        var i = n; var j = m
        fun eq(x: Double, y: Double) = Math.abs(x - y) < 1e-9
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && eq(d[i][j], d[i - 1][j - 1] + sub(a[i - 1], b[j - 1]))) {
                ops.add(Op(a[i - 1], b[j - 1])); i--; j--
            } else if (i > 0 && eq(d[i][j], d[i - 1][j] + del(a[i - 1]))) {
                ops.add(Op(a[i - 1], null)); i--
            } else {
                ops.add(Op(null, b[j - 1])); j--
            }
        }
        ops.reverse()
        return ops
    }
}

/**
 * Ses profili: kullanıcının okuduğu bilinen cümleyi, tanıyıcının duyduğu metinle karşılaştırıp
 * hangi seslerin karıştığını öğrenir (pairs). Bu tablo bulanık eşleştirmeyi kişiselleştirir.
 */
class VoiceProfile {
    val pairs: MutableMap<String, Int> = HashMap()
    var samples: Int = 0
    var okWords: Int = 0
    var totalWords: Int = 0

    private fun sim(h: String, t: String): Double {
        val len = maxOf(h.length, t.length)
        if (len == 0) return 1.0
        return 1.0 - Fuzzy.distance(h, t, pairs) / len
    }

    data class LearnResult(val similarity: Double)

    /** (beklenen, duyulan) çiftinden öğrenir. */
    fun learn(expectedText: String, heardText: String): LearnResult {
        val exp = Tokenizer.tokenize(expectedText)
        val heard = Tokenizer.tokenize(heardText)
        val ops = Align.align(
            heard, exp,
            { h, e -> 1.0 - sim(h.key, e.key) }, { _ -> 0.8 }, { _ -> 0.8 }
        )
        var ok = 0
        for (op in ops) {
            val e = op.b ?: continue
            val h = op.a ?: continue
            if (h.key == e.key) { ok++; continue }
            if (sim(h.key, e.key) < 0.45) continue
            val chars = Align.align(
                h.key.toList(), e.key.toList(),
                { a, b -> Fuzzy.subCost(a, b, pairs) }, { _ -> 1.0 }, { _ -> 1.0 }
            )
            for (c in chars) {
                if (c.a == c.b) continue
                val key = (c.a?.toString() ?: "") + ">" + (c.b?.toString() ?: "")
                pairs[key] = (pairs[key] ?: 0) + 1
            }
        }
        samples += 1
        okWords += ok
        totalWords += exp.size
        return LearnResult(if (exp.isNotEmpty()) ok.toDouble() / exp.size else 1.0)
    }

    val accuracy: Double?
        get() = if (totalWords > 0) okWords.toDouble() / totalWords else null
}
