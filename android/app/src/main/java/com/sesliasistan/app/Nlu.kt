package com.sesliasistan.app

data class Contact(val name: String, val phone: String, val aliases: List<String> = emptyList())
data class AppInfo(val pkg: String, val label: String)

/** Çözümlenmiş komut. */
sealed class Command {
    data class Call(val contact: Contact?, val number: String?, val video: Boolean, val channel: String, val exact: Boolean, val query: String = "") : Command()
    data class Message(val contact: Contact?, val body: String, val channel: String, val exact: Boolean) : Command()
    data class OpenApp(val app: AppInfo?, val name: String, val exact: Boolean) : Command()
    data class Search(val platform: String, val query: String) : Command()
    data class Question(val text: String) : Command()
    object Time : Command()
    object DateCmd : Command()
    object Help : Command()
    object Cancel : Command()
    data class Unknown(val text: String) : Command()
    object None : Command()
}

object Nlu {
    private val FILLER = setOf("lutfen", "hey", "asistan", "bana", "hemen", "simdi", "sesli")
    private val QUESTION_TAIL = setOf("misin", "musun", "misiniz", "musunuz", "mi", "mu", "lutfen")
    private val CALL = setOf("ara", "arar", "arasana", "arayin", "arayalim")
    private val CALL_NOISE = setOf("telefon", "telefonla", "telefonu", "telefonunu", "numarayi", "numarasini", "numara", "cep", "sesli", "hatti")
    private val VIDEO = setOf("goruntulu", "facetime")
    private val MSG_NOUN = setOf("mesaj", "mesaji", "mesajini", "sms", "ileti")
    private val MSG_VERB = setOf("yaz", "yazar", "gonder", "gonderir", "yolla", "yollar", "soyle", "soyler", "ilet", "iletir", "at", "atar")
    private val MSG_NOISE = setOf("mesaj", "mesaji", "mesajini", "sms", "ileti", "yaz", "yazar", "gonder", "gonderir",
        "yolla", "yollar", "soyle", "soyler", "ilet", "iletir", "at", "atar", "diye", "uzerinden", "ile", "bir", "ki", "sunu")
    private val OPEN = setOf("ac", "acar", "baslat", "calistir")
    private val OPEN_NOISE = setOf("uygulamasini", "uygulamasi", "uygulamayi", "uygulama", "programini", "programi", "adli", "isimli")
    private val SEARCH_VERB = setOf("ara", "arar", "arat", "bul", "bulur", "ac", "acar", "cal", "calar", "izle", "oynat", "goster", "dinle", "dinlet")
    private val WH = setOf("nedir", "kimdir", "nerede", "neresi", "nasil", "neden", "nicin", "kac", "hangi", "kim", "hava", "kimin")
    private val YES = setOf("evet", "tamam", "olur", "onayla", "dogru", "gonder", "ara", "yap", "aynen", "he", "peki", "tabii", "tabi")
    private val NO = setOf("hayir", "iptal", "vazgec", "yok", "yanlis", "istemiyorum", "dur", "bosver", "olmaz", "gonderme", "arama")
    private val CANCEL = setOf("iptal", "vazgec", "bosver", "dur", "sus", "kapat")

    private val WHATSAPP = listOf("whatsapp", "vatsap", "watsap", "whatsap", "vatsapp")
    private val PLATFORMS = mapOf(
        "youtube" to listOf("youtube", "yutup", "yutub"),
        "google" to listOf("google", "gugil", "internet", "web"),
        "maps" to listOf("harita", "haritalar", "maps")
    )
    private val NAME_SUFFIXES = listOf(
        "yi", "yu", "i", "u", "ye", "ya", "e", "a", "nin", "nun", "in", "un", "yle", "yla", "le", "la",
        "den", "dan", "ten", "tan", "de", "da", "te", "ta", "mi", "mu", "si", "su", "sini", "sunu", "ni", "nu"
    )

    private fun inList(tok: Token, list: Set<String>, pairs: Map<String, Int>): Boolean {
        val forms = if (tok.suffix.isNotEmpty()) listOf(tok.key, tok.stem) else listOf(tok.key)
        for (f in forms) if (list.contains(f)) return true
        for (w in list) {
            if (w.length < 3 || Math.abs(w.length - tok.key.length) > 2) continue
            if (Fuzzy.distance(tok.key, w, pairs) <= Fuzzy.kwMaxDist(w.length)) return true
        }
        return false
    }

    private fun hasWord(toks: List<Token>, list: Set<String>, pairs: Map<String, Int>): Boolean =
        toks.any { inList(it, list, pairs) }

    private fun variants(tok: Token): List<String> {
        val set = LinkedHashSet<String>()
        set.add(tok.key)
        if (tok.suffix.isNotEmpty()) set.add(tok.stem)
        else for (s in NAME_SUFFIXES) {
            if (tok.key.length - s.length >= 2 && tok.key.endsWith(s)) set.add(tok.key.dropLast(s.length))
        }
        return set.toList()
    }

    data class Hit(val ref: Int, val dist: Double, val exact: Boolean, val start: Int, val end: Int, val ambiguous: Boolean)

    /** entities: her biri için eşanlamlı adlar listesi. En iyi eşleşen varlığın indeksini döner. */
    fun findEntity(toks: List<Token>, names: List<List<String>>, pairs: Map<String, Int>, fullOnly: Boolean = false): Hit? {
        data class Best(var ref: Int, var dist: Double, var score: Double, var size: Int, var start: Int)
        val hits = ArrayList<Best>()
        for ((idx, nameList) in names.withIndex()) {
            var best: Best? = null
            for (name in nameList) {
                val words = Tokenizer.tokenize(name).map { it.key }.filter { it.isNotEmpty() }
                if (words.isEmpty()) continue
                val target = words.joinToString("")
                val limit = Fuzzy.maxDist(target.length)
                val sizes = linkedSetOf(words.size, words.size + 1)
                if (words.size > 1) sizes.add(words.size - 1)
                for (size in sizes) {
                    if (size < 1 || size > toks.size) continue
                    var i = 0
                    while (i + size <= toks.size) {
                        if (fullOnly && (i != 0 || size != toks.size)) { i++; continue }
                        val head = toks.subList(i, i + size - 1).joinToString("") { it.key }
                        for (v in variants(toks[i + size - 1])) {
                            val cand = head + v
                            if (Math.abs(cand.length - target.length) > limit) continue
                            val d = Fuzzy.distance(cand, target, pairs)
                            if (d > limit) continue
                            val score = d + if (size != words.size) 0.05 else 0.0
                            if (best == null || score < best!!.score || (score == best!!.score && size > best!!.size)) {
                                best = Best(idx, d, score, size, i)
                            }
                        }
                        i++
                    }
                }
            }
            if (best != null) hits.add(best!!)
        }
        if (hits.isEmpty()) return null
        hits.sortWith(compareBy({ it.score }, { -it.size }, { it.start }))
        val top = hits[0]
        val ties = hits.count { it.score == top.score && it.size == top.size }
        return Hit(top.ref, top.dist, top.dist == 0.0, top.start, top.start + top.size, ties > 1)
    }

    private fun rawJoin(toks: List<Token>): String = toks.joinToString(" ") { it.raw }.trim()

    private fun rawQuery(toks: List<Token>): String {
        if (toks.isEmpty()) return ""
        val parts = toks.map { it.raw }.toMutableList()
        val last = parts.last()
        val i = last.indexOf('\'')
        if (i > 0) parts[parts.size - 1] = last.substring(0, i)
        return parts.joinToString(" ").trim()
    }

    private fun stripEdges(toks: List<Token>, list: Set<String>, pairs: Map<String, Int>): List<Token> {
        var a = 0; var b = toks.size
        while (a < b && inList(toks[a], list, pairs)) a++
        while (b > a && inList(toks[b - 1], list, pairs)) b--
        return toks.subList(a, b)
    }

    private fun findChannel(toks: List<Token>, pairs: Map<String, Int>): IntArray? {
        for (i in toks.indices) {
            for (size in 1..2) {
                if (i + size > toks.size) continue
                val head = toks.subList(i, i + size - 1).joinToString("") { it.key }
                for (v in variants(toks[i + size - 1])) {
                    val cand = head + v
                    if (WHATSAPP.any { Fuzzy.distance(cand, it, pairs) <= Fuzzy.maxDist(it.length) - 0.5 }) {
                        return intArrayOf(i, i + size)
                    }
                }
            }
        }
        return null
    }

    private fun without(toks: List<Token>, start: Int, end: Int): List<Token> =
        toks.subList(0, start) + toks.subList(end, toks.size)

    fun yesNo(text: String, pairs: Map<String, Int>): String? {
        val toks = Tokenizer.tokenize(text)
        if (toks.isEmpty() || toks.size > 4) return null
        if (toks.any { inList(it, NO, pairs) }) return "no"
        if (toks.any { inList(it, YES, pairs) }) return "yes"
        return null
    }

    /**
     * "Loki" uyandırma kelimesini duyulan metinde arar (peltek toleranslı).
     * Dönen: kelimeden sonrası (komut) ya da ""; bulunamazsa null.
     */
    fun detectWake(text: String, pairs: Map<String, Int>, phrase: String): String? {
        val toks = Tokenizer.tokenize(text)
        if (toks.isEmpty()) return null
        val target = TR.fold(phrase)
        val greet = setOf("hey", "hay", "hi", "ey", "he", "ok", "okey")
        val limit = maxOf(1.5, Fuzzy.maxDist(target.length))
        val scan = minOf(toks.size, 3)
        for (i in 0 until scan) {
            if (i < 2 && greet.contains(toks[i].key)) continue
            for (v in variants(toks[i])) {
                if (Fuzzy.distance(v, target, pairs) <= limit) {
                    return toks.subList(i + 1, toks.size).joinToString(" ") { it.raw }.trim()
                }
            }
        }
        return null
    }

    fun parse(text: String, contacts: List<Contact>, apps: List<AppInfo>, pairs: Map<String, Int>): Command {
        var toks = Tokenizer.tokenize(text)
        while (toks.size > 1 && FILLER.contains(toks[0].key)) toks = toks.subList(1, toks.size)
        while (toks.size > 1 && QUESTION_TAIL.contains(toks.last().key)) toks = toks.subList(0, toks.size - 1)
        if (toks.isEmpty()) return Command.None

        val keys = toks.map { it.key }
        if (keys.contains("saat") && keys.contains("kac")) return Command.Time
        if (keys.contains("tarih") || (keys.contains("bugun") && (keys.contains("gunlerden") || keys.contains("ayin")))) return Command.DateCmd
        if (keys.contains("yardim") || keys.contains("komutlar")) return Command.Help
        if (keys.size == 1 && CANCEL.contains(keys[0])) return Command.Cancel

        // Uygulama açma (baş ya da son)
        parseOpen(toks, apps, pairs, strict = true)?.let { return it }
        // Platform araması: "... youtube'da ara/çal"
        parsePlatformSearch(toks, pairs)?.let { return it }
        // Mesaj
        parseMessage(toks, contacts, pairs)?.let { return it }
        // Arama
        parseCall(toks, contacts, pairs)?.let { return it }
        // Uygulama (gevşek)
        parseOpen(toks, apps, pairs, strict = false)?.let { return it }
        // Soru
        if (toks.any { WH.contains(it.key) }) return Command.Question(text.trim().trimEnd('?', '.', '!'))
        return Command.Unknown(text.trim())
    }

    private fun resolveContact(toks: List<Token>, contacts: List<Contact>, pairs: Map<String, Int>): Triple<Contact?, Boolean, List<Token>> {
        val names = contacts.map { c ->
            val l = ArrayList<String>()
            l.add(c.name); l.addAll(c.aliases)
            val first = Tokenizer.tokenize(c.name)
            if (first.size > 1) l.add(first[0].raw)
            l
        }
        val hit = findEntity(toks, names, pairs) ?: return Triple(null, false, toks)
        if (hit.ambiguous) return Triple(null, false, without(toks, hit.start, hit.end))
        return Triple(contacts[hit.ref], hit.exact, without(toks, hit.start, hit.end))
    }

    private fun parseCall(toks: List<Token>, contacts: List<Contact>, pairs: Map<String, Int>): Command? {
        if (toks.isEmpty()) return null
        if (!inList(toks.last(), CALL, pairs)) return null
        var rest = toks.subList(0, toks.size - 1)
        val video = hasWord(rest, VIDEO, pairs)
        val channel = findChannel(rest, pairs)
        if (channel != null) rest = without(rest, channel[0], channel[1])
        rest = rest.filter { !inList(it, VIDEO, pairs) && !CALL_NOISE.contains(it.key) }
        val ch = if (channel != null) "whatsapp" else "phone"
        if (rest.isEmpty()) return Command.Call(null, null, video, ch, false, "")

        val digits = rest.joinToString("") { it.raw }.replace(Regex("[^\\d+]"), "")
        if (digits.replace(Regex("\\D"), "").length >= 3 && rest.all { it.raw.matches(Regex("[\\d+()\\-\\s]+")) }) {
            return Command.Call(null, digits, video, ch, true, "")
        }
        val (contact, exact, _) = resolveContact(rest, contacts, pairs)
        return Command.Call(contact, null, video, ch, exact, if (contact == null) rawQuery(rest) else "")
    }

    private fun parseMessage(toks: List<Token>, contacts: List<Contact>, pairs: Map<String, Int>): Command? {
        if (toks.isEmpty()) return null
        val last = toks.last()
        val channel = findChannel(toks, pairs)
        val hasNoun = hasWord(toks, MSG_NOUN, pairs)
        val endsVerb = inList(last, MSG_VERB, pairs)
        if (!hasNoun && channel == null && !endsVerb) return null
        if (!hasNoun && inList(last, CALL, pairs) && !endsVerb) return null

        var rest = if (channel != null) without(toks, channel[0], channel[1]) else toks
        val (contact, exact, afterContact) = resolveContact(rest, contacts, pairs)
        rest = afterContact
        val body = TR.capitalize(rawJoin(stripEdges(rest, MSG_NOISE, pairs)))
        val ch = if (channel != null) "whatsapp" else "sms"
        return Command.Message(contact, body, ch, exact)
    }

    private fun parseOpen(toks: List<Token>, apps: List<AppInfo>, pairs: Map<String, Int>, strict: Boolean): Command? {
        if (toks.isEmpty()) return null
        var rest: List<Token>
        if (inList(toks.last(), OPEN, pairs)) rest = toks.subList(0, toks.size - 1)
        else if (toks.size > 1 && OPEN.contains(toks[0].key)) rest = toks.subList(1, toks.size)
        else return null
        rest = rest.filter { !OPEN_NOISE.contains(it.key) }
        if (rest.isEmpty()) return null
        val names = apps.map { listOf(it.label) }
        val hit = findEntity(rest, names, pairs, fullOnly = true)
        if (hit != null) return Command.OpenApp(apps[hit.ref], apps[hit.ref].label, hit.exact)
        if (strict) return null
        return Command.OpenApp(null, rawQuery(rest), false)
    }

    private val LOCATIVE = setOf("da", "de", "ta", "te", "dan", "den", "tan", "ten")

    private fun parsePlatformSearch(toks: List<Token>, pairs: Map<String, Int>): Command? {
        if (toks.size < 2) return null
        if (!inList(toks.last(), SEARCH_VERB, pairs)) return null
        for (i in 0 until toks.size - 1) {
            for (size in intArrayOf(2, 1)) {
                if (i + size > toks.size - 1) continue
                val lastTok = toks[i + size - 1]
                val head = toks.subList(i, i + size - 1).joinToString("") { it.key }
                var stem: String? = null
                if (lastTok.suffix.isNotEmpty() && LOCATIVE.contains(lastTok.suffix)) stem = lastTok.stem
                else if (lastTok.suffix.isEmpty()) {
                    val s = LOCATIVE.firstOrNull { lastTok.key.endsWith(it) && lastTok.key.length - it.length >= 3 }
                    if (s != null) stem = lastTok.key.dropLast(s.length)
                }
                if (stem == null) continue
                val cand = head + stem
                for ((platform, aliases) in PLATFORMS) {
                    if (aliases.any { Fuzzy.distance(cand, it, pairs) <= Fuzzy.maxDist(it.length) - 0.5 }) {
                        val rest = without(toks.subList(0, toks.size - 1), i, i + size)
                        return Command.Search(platform, rawQuery(rest))
                    }
                }
            }
        }
        return null
    }

    fun findContactByText(text: String, contacts: List<Contact>, pairs: Map<String, Int>): Pair<Contact?, Boolean> {
        val names = contacts.map { c -> listOf(c.name) + c.aliases }
        val hit = findEntity(Tokenizer.tokenize(text), names, pairs) ?: return Pair(null, false)
        if (hit.ambiguous) return Pair(null, false)
        return Pair(contacts[hit.ref], hit.exact)
    }
}
