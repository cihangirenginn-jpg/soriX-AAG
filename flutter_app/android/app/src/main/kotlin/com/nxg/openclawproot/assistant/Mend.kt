package com.nxg.openclawproot.assistant

/**
 * One wrong letter of the open hearing, put right with the words our commands are made of:
 * "seneri kapat" is "feneri kapat". Only asked when the sentence as it was heard means nothing.
 */
object Mend {
    private const val LEAST = 5

    private val words: Map<String, String> by lazy {
        (Catalog.spoken + CommandParser.grammar + LocalParser.vocabulary).flatMap { it.split(" ") }
            .filter { it.isNotEmpty() && it != CommandParser.WAKE_WORD }.associateBy(CommandParser::fold)
    }

    /** Taken from recordings: what is heard for a short word next to one that settles it. */
    private val PAIRS = mapOf("sesi" to mapOf("kiz" to "kıs", "kisi" to "kıs", "kirs" to "kıs"))

    /** The same for the word before: "adam kur" is "alarm kur", "anne menüye dön" is "ana menüye dön". */
    private val BEFORE = mapOf(
        "kur" to mapOf("adam" to "alarm", "alan" to "alarm", "aldim" to "alarm", "alarim" to "alarm"),
        "cek" to mapOf("telfi" to "selfi", "serfi" to "selfi", "sefi" to "selfi", "celfi" to "selfi", "selvi" to "selfi"),
        "menuye" to mapOf("anne" to "ana", "anaya" to "ana"), "sayfaya" to mapOf("anne" to "ana", "anaya" to "ana"),
        "ekrana" to mapOf("anne" to "ana", "anaya" to "ana")
    )

    /** "Kapattı" for a quick "kapat". Somebody who called us gives orders, and does not tell stories. */
    private val ENDINGS = mapOf(
        "kapatti" to "kapat", "duraklatti" to "duraklat", "durakla" to "duraklat", "duraklar" to "duraklat",
        "aldi" to "al", "yukseldi" to "yükselt", "yukseltti" to "yükselt", "kuculdu" to "küçült", "kucultu" to "küçült",
        "actim" to "aç", "acti" to "aç", "kisti" to "kıs", "gosterdi" to "göster", "kaydirdi" to "kaydır",
        "gitti" to "git", "cikti" to "çık", "caldi" to "çal"
    )

    private fun oneApart(a: String, b: String): Boolean {
        if (a == b || kotlin.math.abs(a.length - b.length) > 1) return false
        val from = a.zip(b).takeWhile { it.first == it.second }.size
        val x = a.drop(from); val y = b.drop(from)
        return if (x.length == y.length) x.drop(1) == y.drop(1) else if (x.length > y.length) x.drop(1) == y else x == y.drop(1)
    }

    /** The sentence with its slips put right, or null when there is nothing to put right. */
    fun of(text: String, called: Boolean): String? {
        val said = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val fixed = said.mapIndexed { i, w ->
            val f = CommandParser.fold(w)
            PAIRS[said.getOrNull(i - 1)?.let(CommandParser::fold)]?.get(f)
                ?: BEFORE[said.getOrNull(i + 1)?.let(CommandParser::fold)]?.get(f)
                ?: (if (called && i > 0 && i == said.lastIndex) ENDINGS[f] else null)
                ?: if (f.length < LEAST || f in words || Understanding.bare(f) != null) w
                // Two words it could be are none.
                else words.keys.filter { it.length >= LEAST && oneApart(f, it) }.singleOrNull()?.let(words::getValue) ?: w
        }
        return fixed.joinToString(" ").takeIf { fixed != said }
    }
}
