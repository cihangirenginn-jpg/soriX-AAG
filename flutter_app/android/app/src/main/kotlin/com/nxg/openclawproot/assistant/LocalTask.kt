package com.nxg.openclawproot.assistant

/** One thing the phone can do by itself, without any server. */
sealed interface LocalTask {
    data class Device(val command: Command) : LocalTask
    /** [no] is set when the user said only a number, which can also be the label of a key. */
    data class Tap(val name: String, val no: Int?) : LocalTask
    data class Type(val text: String) : LocalTask
    data class Search(val text: String) : LocalTask
    data class Web(val text: String) : LocalTask
    data class Scroll(val direction: String) : LocalTask
    data class Numbers(val show: Boolean) : LocalTask
    data class OpenApp(val name: String) : LocalTask
    data object Recents : LocalTask
    data class Alarm(val hour: Int, val minute: Int) : LocalTask
    data class Timer(val seconds: Int) : LocalTask
    /** A command of the catalog. */
    data class Run(val id: String) : LocalTask
    /** A page of the phone's settings, see [Places]. */
    data class Go(val place: String) : LocalTask
    /** A kind of app, see [com.nxg.openclawproot.assistant.Use]. */
    data class Open(val use: com.nxg.openclawproot.assistant.Use) : LocalTask
    /** Shows a number ready to be called. The user presses the button. */
    data class Dial(val name: String, val number: String) : LocalTask
}

/** Understands spoken requests about the app on the screen. Pure Kotlin, covered by unit tests. */
object LocalParser {
    private val TAP = setOf("dokun", "bas", "tikla", "sec")
    private val OPEN = setOf("ac", "acar", "acin", "acsana", "baslat", "calistir")
    private val FIND = setOf("ara", "arat")
    private val ONLINE = setOf("internette", "internetten", "internetde", "webde")
    private val SHOW = setOf("goster", "ac", "gelsin")
    private val HIDE = setOf("gizle", "kapat", "kaldir")
    private val MOVE = setOf("in", "cik", "kaydir", "kay", "kaydi", "kaldir", "git", "gec", "indir")
    private val FILLER = setOf("dugmesine", "dugmesi", "tusuna", "tusu", "numaraya", "numara", "yazisina", "simgesine")

    private val DIGITS = listOf(
        "sifir" to 0, "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "dord" to 4, "bes" to 5, "alti" to 6,
        "yedi" to 7, "sekiz" to 8, "dokuz" to 9
    )
    private val TENS = listOf(
        "on" to 10, "yirmi" to 20, "otuz" to 30, "kirk" to 40, "elli" to 50, "altmis" to 60, "yetmis" to 70,
        "seksen" to 80, "doksan" to 90
    )
    /** Yediye, yedide, yediyi, yedinci... */
    private val ENDING = Regex("(y?[aeiu]|[dt][ae]|n?[iu]?nc[iu](y?[aei])?)?")

    private val CASE = Regex("(l[ae]r)?([iu]m|[iu]n|s?[iu])?([yn]?[aeiu]|n?[dt][ae]n?)?")
    private val SOFT = mapOf('k' to 'g', 'p' to 'b', 't' to 'd')

    /** Words for the recogniser besides what is on the screen. All known to the model. */
    val vocabulary = listOf(
        CommandParser.WAKE_WORD, "dokun", "bas", "tıkla", "seç", "aç", "göster", "kapat", "numara", "numaraya",
        "numaraları", "numaraları göster", "numaraları kapat", "aşağı in", "yukarı çık", "sağa git", "sola git",
        "son uygulamalar", "geri dön", "ana ekrana dön", "alarm kur", "sayaç kur", "sayaç başlat", "dakika", "saniye",
        "saat", "sabah", "akşam", "gece", "buçukta", "buçuğa", "düğmesine", "ve", "sıfır", "sıfıra",
        "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz", "on", "yirmi", "otuz", "kırk", "elli",
        "altmış", "yetmiş", "seksen", "doksan",
        "bire", "ikiye", "üçe", "dörde", "beşe", "altıya", "yediye", "sekize", "dokuza", "ona", "yirmiye", "kırka", "elliye",
        "birde", "ikide", "üçte", "dörtte", "beşte", "altıda", "yedide", "sekizde", "dokuzda", "onda"
    )

    private fun fold(s: String) = CommandParser.fold(s)

    /** "asistan" in the closed grammar may be followed by a device word that only looks like the whole request. */
    fun mentionsScreen(text: String) = fold(text).split(" ").any { it in TAP || it in FIND || it == "yaz" }

    /** Every step of a request, or empty when any part is unclear. [text] keeps its own spelling for writing. */
    fun parse(text: String, numbered: Boolean = false): List<LocalTask> {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        if (fold(tokens[0]) != "yaz") {
            val parts = mutableListOf(mutableListOf<String>())
            for (t in tokens) if (fold(t) in setOf("ve", "sonra")) parts += mutableListOf<String>() else parts.last() += t
            val filled = parts.filter { it.isNotEmpty() }
            val steps = filled.map { one(it, numbered && filled.size == 1) }
            if (steps.isNotEmpty() && steps.none { it == null }) return steps.filterNotNull()
        }
        return listOfNotNull(one(tokens, numbered))
    }

    private fun one(tokens: List<String>, numbered: Boolean): LocalTask? {
        val f = tokens.map(::fold)
        val w = f.flatMap { it.split(" ") }.filter { it.isNotEmpty() }
        if (w.isEmpty()) return null
        fun without(i: Int) = tokens.filterIndexed { n, _ -> n != i }.joinToString(" ").takeIf { it.isNotBlank() }

        if (f.first() == "yaz") return without(0)?.let { LocalTask.Type(it) }
        if (f.last() == "yaz") return without(tokens.lastIndex)?.let { LocalTask.Type(it) }
        // The last word of a long question is often swallowed, so the first one is enough here.
        if (f.first().startsWith("internet") && tokens.size > 2 && f.last() !in TAP + OPEN + HIDE) {
            return LocalTask.Web(tokens.drop(1).let { if (f.last() in FIND) it.dropLast(1) else it }.joinToString(" "))
        }
        val find = if (f.last() in FIND) tokens.lastIndex else if (f.first() in FIND) 0 else -1
        if (find >= 0) {
            val online = f.any { it in ONLINE }
            val what = tokens.filterIndexed { i, _ -> i != find && f[i] !in ONLINE }.joinToString(" ")
            return if (what.isBlank()) null else if (online) LocalTask.Web(what) else LocalTask.Search(what)
        }
        if (w.last() in TAP) {
            val name = w.dropLast(1).dropLastWhile { it in FILLER }.filter { it !in setOf("numara", "numaraya") }
            return if (name.isEmpty() || name[0] in OPEN || name[0] == "ve") null else LocalTask.Tap(name.joinToString(" "), number(name))
        }
        if (w.any { it.startsWith("numaralar") || it.startsWith("sayilar") }) return when {
            w.any { it in HIDE } -> LocalTask.Numbers(false)
            w == listOf("numaralar") || w.any { it in SHOW } -> LocalTask.Numbers(true)
            else -> null
        }
        if (w.any { it.startsWith("alarm") || it.startsWith("sayac") || it.startsWith("zamanlayici") }) return time(w)
        val direction = w.firstNotNullOfOrNull { mapOf("asagi" to "asagi", "asagiya" to "asagi", "yukari" to "yukari",
            "yukariya" to "yukari", "saga" to "saga", "sola" to "sola")[it] }
        if (direction != null && w.size <= 3 && (w.any { it in MOVE } || w.size == 1)) return LocalTask.Scroll(direction)
        if (w.size == 2 && w[0] == "son" && w[1].startsWith("uygulama")) return LocalTask.Recents

        CommandParser.parse(w.joinToString(" ")).singleOrNull()?.let { return LocalTask.Device(it) }
        if (w.last() in OPEN && w.size in 2..5 && "ve" !in w && number(w.dropLast(1)) == null) {
            // "whatsapp uygulamasını aç" names WhatsApp.
            val name = w.dropLast(1).let { if (it.size > 1 && it.last().startsWith("uygulama")) it.dropLast(1) else it }
            return LocalTask.OpenApp(name.joinToString(" "))
        }
        if (numbered) number(w.dropLastWhile { it in FILLER })?.let { return LocalTask.Tap(w.joinToString(" "), it) }
        return null
    }

    private fun value(word: String, table: List<Pair<String, Int>>) =
        table.firstOrNull { (stem, _) -> word.startsWith(stem) && ENDING.matches(word.removePrefix(stem)) }?.second

    /** "yirmi uce" is 23, "yedi kirk bes" is 7 and 45. Words that are no numbers are skipped. */
    fun numbers(w: List<String>): List<Int> {
        val out = mutableListOf<Int>()
        var tens = false
        for (word in w) {
            val plain = word.toIntOrNull()
            val ten = value(word, TENS)
            val digit = value(word, DIGITS)
            when {
                plain != null -> { out += plain; tens = false }
                ten != null -> { out += ten; tens = true }
                digit != null -> { if (tens && digit > 0) out[out.lastIndex] += digit else out += digit; tens = false }
                else -> tens = false
            }
        }
        return out
    }

    /** The number, only if nothing else was said. */
    fun number(w: List<String>): Int? {
        if (w.isEmpty() || w.any { it.toIntOrNull() == null && value(it, TENS) == null && value(it, DIGITS) == null }) return null
        return numbers(w).singleOrNull()
    }

    private fun time(w: List<String>): LocalTask? {
        // Quarters and "to seven" are easy to get wrong, and a wrong alarm is worse than none.
        if (w.any { it.startsWith("ceyre") || it == "kala" || it == "var" || it == "yarin" || it.startsWith("sil") || it in HIDE }) return null
        val half = w.any { it.startsWith("bucu") }
        val n = numbers(w)
        val hours = w.indexOfFirst { it == "saatlik" || it == "saat" }
        val minutes = w.any { it.startsWith("dakika") }
        val seconds = w.any { it.startsWith("saniye") }
        if (minutes || seconds || w.any { it.startsWith("sayac") || it.startsWith("zamanlayici") }) {
            if (n.size != 1 || n[0] <= 0 || minutes && seconds) return null
            val unit = if (minutes) 60 else if (seconds) 1 else if (hours > 0) 3600 else return null
            val total = n[0] * unit + if (half) unit / 2 else 0
            return if (total in 1..86400) LocalTask.Timer(total) else null
        }
        if (n.size !in 1..2 || half && n.size == 2) return null
        var hour = n[0]
        val minute = if (half) 30 else n.getOrElse(1) { 0 }
        when {
            w.any { it.startsWith("aksam") } && hour in 4..11 -> hour += 12
            "gece" in w && hour in 8..11 -> hour += 12
            "gece" in w && hour == 12 -> hour = 0
            w.any { it.startsWith("ogle") } && hour in 1..6 -> hour += 12
        }
        return if (hour in 0..23 && minute in 0..59) LocalTask.Alarm(hour, minute) else null
    }

    /**
     * Indexes of the labels that fit best. One result is certain, several are equally good.
     * The spoken word may have an ending the label does not have: "ayarlara" for "Ayarlar".
     */
    fun match(spoken: String, labels: List<String>): List<Int> {
        val wanted = ScreenRules.words(spoken)
        val exact = best(wanted, labels)
        // Short words are easily misheard: "al internete" for "ağ ve internete".
        val long = wanted.filter { it.length > 3 }
        return if (exact.isEmpty() && long.isNotEmpty() && long.size < wanted.size) best(long, labels) else exact
    }

    private fun best(wanted: List<String>, labels: List<String>): List<Int> {
        if (wanted.isEmpty()) return emptyList()
        var best = 0.0
        val found = mutableListOf<Int>()
        labels.forEachIndexed { i, label ->
            val have = ScreenRules.words(label)
            val parts = wanted.map { s -> have.maxOfOrNull { likeness(s, it) } ?: 0.0 }
            if (parts.any { it == 0.0 }) return@forEachIndexed
            // Prefer the label that says this and little else.
            // A row is its title, a comma and a value: "Pil, %82". The value must not count against it.
            val title = ScreenRules.words(label.substringBefore(',')).ifEmpty { have }
            val score = parts.average() + 1.0 / (title.size + 1) + if (likeness(wanted[0], title[0]) > 0) 0.2 else 0.0
            if (score > best + 0.001) { found.clear(); best = score }
            if (score > best - 0.001) found += i
        }
        return found
    }

    private fun likeness(spoken: String, label: String): Double {
        if (spoken == label) return 1.0
        value(spoken, DIGITS + TENS)?.let { if (label == it.toString()) return 1.0 }
        if (label.length < 2) return 0.0
        if (spoken.startsWith(label)) return if (CASE.matches(spoken.drop(label.length))) 0.9 else 0.0
        // The last letter can soften: kitaplik, kitapliga.
        val soft = SOFT[label.last()] ?: return 0.0
        val stem = label.dropLast(1) + soft
        return if (label.length > 3 && spoken.startsWith(stem) && CASE.matches(spoken.drop(stem.length))) 0.8 else 0.0
    }

    /** What the words on the screen can sound like. The recogniser drops those it does not know. */
    fun spokenForms(labels: List<String>): List<String> {
        val out = linkedSetOf<String>()
        for (label in labels) {
            val words = label.lowercase(java.util.Locale("tr")).split(Regex("[^\\p{L}]+")).filter { it.length > 1 }.take(6)
            for (word in words) {
                out += word
                val vowel = word.lastOrNull { it in "aeıioöuü" } ?: continue
                val a = if (vowel in "aıou") "a" else "e"
                val i = when (vowel) { 'a', 'ı' -> "ı"; 'e', 'i' -> "i"; 'o', 'u' -> "u"; else -> "ü" }
                if (word.last() in "aeıioöuü") out += listOf("${word}y$a", "${word}y$i", "${word}n$a", "${word}n$i")
                else {
                    out += listOf(word + a, word + i)
                    if (word.last() == 'k') out += listOf(word.dropLast(1) + "ğ" + a, word.dropLast(1) + "ğ" + i)
                }
            }
            if (out.size > 600) break
        }
        return out.toList()
    }
}
