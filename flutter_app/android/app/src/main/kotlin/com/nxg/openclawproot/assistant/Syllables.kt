package com.nxg.openclawproot.assistant

/**
 * Turkish words by their sound. The voice model only knows whole words, so for an unclear sentence
 * we let it choose among syllables instead and look for the command that sounds most like them.
 */
object Syllables {
    private const val VOWELS = "aeıioöuüâîû"

    /** Letters that a microphone, or another way of speaking, easily turns into each other. */
    private val GROUPS = listOf("ae", "ıi", "oö", "uü", "ou", "öü", "ıu", "iü", "ei", "bp", "cç", "dt", "fv", "gkğh", "jşs", "sz", "cj", "mn", "ğy", "lr")
    private const val NEAR = 0.35
    private const val VOWEL_FOR_VOWEL = 0.6
    private const val LOST = 0.8
    /** These are hardly spoken, so losing one is nothing. */
    private const val SOFT_LOST = 0.35

    private const val FIRST = 3.0

    private val kinds = HashMap<Int, Double>().apply {
        for (g in GROUPS) for (a in g) for (b in g) if (a != b) put(a.code * 1000 + b.code, NEAR)
        for (a in VOWELS) for (b in VOWELS) if (a != b) putIfAbsent(a.code * 1000 + b.code, VOWEL_FOR_VOWEL)
    }

    /** "feneri" becomes fe, ne, ri. Every syllable has one vowel and starts with at most one consonant. */
    fun split(word: String): List<String> {
        val out = ArrayDeque<String>()
        var end = word.length
        while (end > 0) {
            var vowel = end - 1
            while (vowel >= 0 && word[vowel] !in VOWELS) vowel--
            if (vowel < 0) { // Consonants before the first vowel: "spor".
                if (out.isEmpty()) out.addFirst(word.substring(0, end)) else out[0] = word.substring(0, end) + out[0]
                break
            }
            val start = if (vowel > 0 && word[vowel - 1] !in VOWELS) vowel - 1 else vowel
            out.addFirst(word.substring(start, end))
            end = start
        }
        return out
    }

    /** For the screen: "feneri aç" becomes "fe·ne·ri  aç". */
    fun shown(text: String): String = text.replace("[unk]", " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("  ") { split(it).joinToString("·") }

    /**
     * Syllables the voice model cannot listen for, each with the word it knows that sounds most like
     * it. Written by ModelTraining.
     */
    private val spare: Map<String, String> by lazy {
        Syllables::class.java.getResourceAsStream("/anlama/heceler.txt")?.bufferedReader()?.use { r ->
            r.readLines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        }.orEmpty()
    }

    /** Every sentence we know in syllables, and every syllable alone, so that a strange order is heard too. */
    val grammar: List<String> by lazy {
        fun known(word: String) = split(word).map { spare[it] ?: it }
        val whole = Catalog.spoken.map { s -> s.split(" ").flatMap(::known) }
        (whole.map { "${CommandParser.WAKE_WORD} " + it.joinToString(" ") } + whole.flatten() + CommandParser.WAKE_WORD).distinct()
    }

    private fun letters(text: String) = text.lowercase(java.util.Locale.forLanguageTag("tr")).filter { it.isLetter() }

    /** 1 for the same sound, about 0 for nothing in common. */
    fun alike(a: String, b: String): Double = near(letters(a), letters(b))

    private fun near(x: String, y: String): Double {
        if (x.isEmpty() || y.isEmpty()) return 0.0
        fun lost(c: Char) = if (c == 'ğ' || c == 'h' || c == 'y') SOFT_LOST else LOST
        var row = DoubleArray(y.length + 1)
        for (j in y.indices) row[j + 1] = row[j] + lost(y[j])
        for (c in x) {
            val next = DoubleArray(y.length + 1); next[0] = row[0] + lost(c)
            for (j in y.indices) {
                val swap = if (c == y[j]) 0.0 else kinds[c.code * 1000 + y[j].code] ?: 1.0
                next[j + 1] = minOf(next[j] + lost(y[j]), row[j + 1] + lost(c), row[j] + swap)
            }
            row = next
        }
        return 1.0 - row[y.length] / maxOf(x.length, y.length)
    }

    /**
     * The sentence that sounds most like what was heard. [lead] is how far ahead it is of the next one
     * that means something else, [second] how well the other ears agree with the best one.
     */
    class Match(val text: String, val steps: List<LocalTask>, val alike: Double, val lead: Double, val second: Double)

    private class Sentence(val text: String, val letters: String, val meaning: List<LocalTask>)

    /** Saying no sounds almost like saying yes, so every no is in the list too, without a meaning. */
    private fun refusal(s: String) = when {
        s.endsWith("aç") || s.endsWith("kapat") || s.endsWith("dur") || s.endsWith("at") || s.endsWith("yap") || s.endsWith("başlat") || s.endsWith("artır") -> s + "ma"
        s.endsWith("göster") || s.endsWith("geç") || s.endsWith("gir") || s.endsWith("ver") || s.endsWith("çek") || s.endsWith("değiştir") -> s + "me"
        else -> null
    }

    private val sentences: List<Sentence> by lazy {
        (Catalog.spoken + CommandParser.grammar).distinct().flatMap { s ->
            val steps = Understanding.of(s).steps
            if (steps.isEmpty() || Understanding.refuses(s)) emptyList()
            else listOfNotNull(Sentence(s, letters(s), steps), refusal(s)?.let { Sentence(it, letters(it), emptyList()) })
        }
    }

    /**
     * Weighs several hearings of the same sound. The first one counts most: it only knows our
     * sentences, so it is right most often, but it also always finds something.
     */
    fun closest(vararg hearings: String): Match? {
        val said = hearings.map(::letters)
        val main = said.firstOrNull { it.length >= 3 } ?: return null
        val weights = said.mapIndexed { i, s -> if (s.length < 3) 0.0 else if (i == 0) FIRST else 1.0 }
        val scored = sentences.filter { it.letters.length in main.length / 2..main.length * 2 }.map { c ->
            val each = said.map { near(it, c.letters) }
            Triple(c, each.indices.sumOf { each[it] * weights[it] } / weights.sum(), each)
        }
        val best = scored.maxByOrNull { it.second } ?: return null
        if (best.first.meaning.isEmpty()) return null
        val other = scored.filter { it.first.meaning != best.first.meaning }.maxOfOrNull { it.second } ?: 0.0
        val witness = said.indices.filter { said[it] !== main }.maxOfOrNull { best.third[it] } ?: 0.0
        return Match(best.first.text, best.first.meaning, best.third[said.indexOf(main)], best.second - other, witness)
    }
}
