package com.nxg.openclawproot.assistant

/**
 * Turkish text to the phonetic symbols the voice was trained on. Turkish is written almost
 * exactly as it is spoken, so a small table replaces a pronunciation engine.
 * Pure, so it is unit tested.
 */
object Pronounce {
    private const val VOWELS = "aeıioöuü"
    private const val BACK = "aıou"
    private const val FRONT = "eiöü"
    private val unstressed = setOf("mi", "mı", "mu", "mü", "da", "de", "ve", "ile", "ya")
    private val hats = mapOf('â' to 'a', 'î' to 'i', 'û' to 'u', 'ô' to 'o', 'q' to 'k', 'w' to 'v')
    private val plain = mapOf('b' to "b", 'c' to "dʒ", 'ç' to "tʃ", 'd' to "d", 'f' to "f", 'h' to "h", 'j' to "ʒ", 'm' to "m",
        'n' to "n", 'p' to "p", 'r' to "ɾ", 's' to "s", 'ş' to "ʃ", 't' to "t", 'v' to "v", 'y' to "j", 'z' to "z")
    private val open = mapOf('a' to "a", 'e' to "e", 'ı' to "ɯ", 'i' to "i", 'o' to "o", 'ö' to "œ", 'u' to "u", 'ü' to "y")
    private val closed = open + mapOf('e' to "ɛ", 'i' to "ɪ", 'o' to "ɔ", 'u' to "ʊ", 'ü' to "ʏ")
    private val ongoing = Regex("[ıiuü]yor")

    fun of(text: String): String {
        val out = StringBuilder()
        for (part in Regex("[\\p{L}]+|[.,!?;:]|\\s+").findAll(text.lowercase(java.util.Locale("tr")))) {
            val token = part.value
            when {
                token[0].isLetter() -> out.append(word(token))
                token[0].isWhitespace() -> if (out.isNotEmpty() && !out.endsWith(" ")) out.append(' ')
                else -> { while (out.endsWith(" ")) out.setLength(out.length - 1); out.append(token) }
            }
        }
        return out.toString().trim()
    }

    fun word(raw: String): String {
        val w = raw.map { hats[it] ?: it }.joinToString("").replace("x", "ks").filter { it in VOWELS || it in plain || it in "gğkl" }
        val stress = when {
            w in unstressed -> -1
            else -> ongoing.find(w)?.range?.first ?: w.indexOfLast { it in VOWELS }
        }
        val out = StringBuilder()
        var i = 0
        while (i < w.length) {
            val c = w[i]
            val before = w.getOrNull(i - 1)
            val next = w.getOrNull(i + 1)
            if (c in VOWELS) {
                if (i == stress) out.append('ˈ')
                out.append(vowel(c, next, w.getOrNull(i + 2)))
            } else if (c == 'ğ') {
                when (before) {
                    'i', 'e' -> out.append('j')
                    null -> {}
                    else -> {
                        out.append('ː')
                        // "ağaç" is one long vowel.
                        if (next == before && before in VOWELS) {
                            if (i + 1 == stress) out.insert(out.length - 2, 'ˈ')
                            i++
                        }
                    }
                }
            } else {
                out.append(when (c) {
                    'k' -> if (next != null && next in FRONT) "c" else "k"
                    'g' -> if (next != null && next in FRONT) "ɟ" else "ɡ"
                    'l' -> if ((next != null && next in BACK) || (before != null && before in BACK && (next == null || next !in FRONT))) "ɫ" else "l"
                    else -> plain.getValue(c)
                })
                if (next == c) { out.append('ː'); i++ }
            }
            i++
        }
        return out.toString()
    }

    private fun vowel(c: Char, next: Char?, afterNext: Char?): String {
        val shut = next != null && next !in VOWELS && next != 'ğ' && (afterNext == null || afterNext !in VOWELS)
        if (c == 'e' && shut && next!! in "rnml") return "æ"
        return if (next == null || shut) closed.getValue(c) else open.getValue(c)
    }

    private val ones = listOf("", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
    private val tens = listOf("", "on", "yirmi", "otuz", "kırk", "elli", "altmış", "yetmiş", "seksen", "doksan")

    fun number(n: Int): String {
        if (n == 0) return "sıfır"
        val parts = ArrayList<String>()
        if (n >= 1000) { if (n / 1000 > 1) parts += number(n / 1000); parts += "bin" }
        val h = n / 100 % 10
        if (h > 0) { if (h > 1) parts += ones[h]; parts += "yüz" }
        if (n / 10 % 10 > 0) parts += tens[n / 10 % 10]
        if (n % 10 > 0) parts += ones[n % 10]
        return parts.joinToString(" ")
    }
}
