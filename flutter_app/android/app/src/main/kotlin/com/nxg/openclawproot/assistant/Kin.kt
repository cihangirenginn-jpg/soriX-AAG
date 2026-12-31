package com.nxg.openclawproot.assistant

/**
 * How two Turkish sentences are related, by their words. A lesson about "eve geldim" is also about
 * "şimdi eve geldim", perhaps about "eve geliyorum", and never about "eve gelmedim". Counting letters
 * cannot tell these apart: the opposite is often the sentence with the fewest changed letters.
 */
object Kin {
    /** Words that change nothing about what is wanted. "Yarın", "henüz" and "annem" do. */
    private val SMALL = setOf("ben", "biz", "benim", "bizim", "simdi", "su", "an", "anda", "artik", "ya", "hadi", "haydi", "tamam", "nihayet", "iste", "yine", "gene",
        "hemen", "bak", "bakalim", "burada", "burda", "cok", "biraz", "hic", "galiba", "sanirim", "bir", "de", "da", "ki", "valla", "abi", "lutfen", "asistan", "sorix", "canim")
    private val ASKING = setOf("mi", "mu", "misin", "musun", "miyim", "muyum", "miyiz", "muyuz")
    private val WISH = setOf("istiyorum", "istiyoruz", "isterim", "lazim", "gerek", "gerekiyor")

    /** What may follow a stem and leave it the same word. In folded letters, so "i" is also "ı". */
    private val ENDING = Regex(
        "((y?[ae])?m[ae]?|y?[ae]bil)?" + // not, cannot, can
            "([iu]?yor|d[iu]|t[iu]|m[iu]s|y?[ae]c[ae][gk]|m[ae]k|[ae]z|z|[iuae]?r)?" + // when
            "(l[ae]r)?([iu]?m[iu]?z?|[iu]?n|s[iu]n?|[iu]?z|k|[iu]k)?" + // whose, who
            "(y?[iuae]|n[iu]n|n[iu]|n[ae]|n?[dt][ae]n?|l[ae])?(y?[iu]m|y?[iu]z)?" // which case
    )
    private val NOT = Regex("(y?[ae])?m([ae]([dzyms].*)?|[iu]yor.*)")
    private val FROM = Regex(".*[dt][ae]n")
    /** Said about oneself. What somebody else does is another matter. */
    private val SELF = Regex(".*(m|(?<!m[ae])z|[dt][iu]k)")
    private const val HEARD = 0.6

    private enum class Pair { SAME, FORM, AGAINST, OTHER }

    private class Said(text: String) {
        val all = CommandParser.fold(text).split(" ").filter { it.isNotEmpty() }
        val asks = all.any { it in ASKING }
        val wish = all.lastOrNull() in WISH
        /** "Çekmek istiyorum" is one wish, not two words. */
        val words = all.filterIndexed { i, w -> w !in SMALL && w !in ASKING && !(w in WISH && i > 0 && all[i - 1].let { it.endsWith("mek") || it.endsWith("mak") }) }
    }

    private fun hard(c: Char) = when (c) { 'g' -> 'k'; 'd' -> 't'; 'b' -> 'p'; else -> c }

    private fun pair(a: String, b: String): Pair {
        if (a == b) return Pair.SAME
        var n = 0
        while (n < a.length && n < b.length && hard(a[n]) == hard(b[n])) n++
        // "İzle" becomes "izli" before "yor".
        fun narrow(s: String, t: String) = n < s.length && n < t.length && s[n] in "iu" && s.startsWith("yor", n + 1) && t[n] in "ae"
        if (narrow(a, b) || narrow(b, a)) n++
        // The common letters may reach into the endings, so every shorter stem is tried as well.
        var form = false
        for (i in n downTo 2) {
            val x = a.drop(i); val y = b.drop(i)
            if (!ENDING.matches(x) || !ENDING.matches(y)) continue
            if (NOT.matches(x) != NOT.matches(y)) { if (i >= 3) return Pair.AGAINST; continue }
            form = form || i >= 3 || a.length <= 3 || b.length <= 3
        }
        return if (!form) Pair.OTHER else if (FROM.matches(a) != FROM.matches(b)) Pair.AGAINST else Pair.FORM
    }

    /** Two forms of one word: "feneri" and "fener", "açtın" and "aç". */
    fun word(a: String, b: String) = pair(a, b).let { it == Pair.SAME || it == Pair.FORM } || root(a) == root(b)
    private fun root(w: String) = Understanding.bare(w) ?: PAST.replace(w, "").let { Understanding.bare(it) ?: it }
    private val PAST = Regex("(m[ae])?[dt][iu]([mnk]|niz)?$")

    /** Nothing but small words and the order differ. */
    fun same(a: String, b: String): Boolean {
        val x = Said(a); val y = Said(b)
        return x.words.isNotEmpty() && x.asks == y.asks && x.words.sorted() == y.words.sorted()
    }

    /** "Bodrumda" and "merdivenlerde", "harfleri" and "kelimeleri": another thing in the same role. */
    private val ROLE = listOf("[dt][ae]", "l[ae]r[iu]", "[iu]n[iu]n|(?<=[aeiu])n[iu]n|[iu]m[iu]n").map { Regex(".{2,}($it)") }
    private fun sibling(a: String, b: String) = ROLE.any { it.matches(a) && it.matches(b) }

    /**
     * The same words in another form: "derse girdim" for "derse giriyorum". In a sentence of three
     * words or more one of them may also be another place or thing.
     */
    fun related(a: String, b: String): Boolean {
        val x = Said(a); val y = Said(b)
        if (x.words.isEmpty() || x.words.size != y.words.size || x.asks != y.asks) return false
        val left = y.words.toMutableList()
        val open = mutableListOf<String>()
        for (w in x.words) (left.firstOrNull { pair(w, it) == Pair.SAME } ?: left.firstOrNull { pair(w, it) == Pair.FORM })?.let(left::remove) ?: open.add(w)
        if (open.isNotEmpty() && (open.size > 1 || x.words.size < 3 || !sibling(open[0], left[0]) || pair(open[0], left[0]) == Pair.AGAINST)) return false
        return x.wish || y.wish || SELF.matches(x.words.last()) == SELF.matches(y.words.last())
    }

    /** One says what the other denies, or only asks: these must never share a meaning. */
    fun against(a: String, b: String): Boolean {
        val x = Said(a); val y = Said(b)
        return x.asks != y.asks || x.words.any { w -> w !in y.words && y.words.any { it !in x.words && pair(w, it) == Pair.AGAINST } }
    }

    private val DOWN = listOf("kucult", "azalt", "dusur")
    private val UP = listOf("buyut", "yukselt", "artir", "arttir")
    private val STORE = listOf("magaza", "market", "store", "indir", "yukle", "kur")
    private val APP = Regex("uygulama(yi|sini)? ac")

    /** An idea of the language model that the words themselves rule out: the other direction, or the store for "banka uygulamasını aç". */
    fun astray(said: String, means: String): Boolean {
        val x = CommandParser.fold(said); val y = CommandParser.fold(means)
        fun String.has(stems: List<String>) = split(" ").any { w -> stems.any(w::startsWith) }
        val turned = x.has(DOWN) && !x.has(UP) && y.has(UP) || x.has(UP) && !x.has(DOWN) && y.has(DOWN)
        return turned || "magaza" in y && APP.containsMatchIn(x) && !x.has(STORE)
    }

    /** Whether [b] may be [a], heard badly: then every word still sounds like its counterpart. */
    fun misheard(a: String, b: String): Boolean {
        if (against(a, b)) return false
        val x = Said(a).words; val y = Said(b).words
        return x.size != y.size || x.zip(y).all { (v, w) -> SecondPass.alike(v, w) >= HEARD || pair(v, w) == Pair.FORM }
    }
}
