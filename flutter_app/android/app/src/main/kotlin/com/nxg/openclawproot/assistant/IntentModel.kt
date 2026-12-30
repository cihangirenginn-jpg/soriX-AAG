package com.nxg.openclawproot.assistant

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * A small trained model that finds the catalog command a sentence means. Trained on the computer by
 * ModelTraining in src/test, used on the phone without any connection. Pure Kotlin.
 */
class IntentModel(val names: List<String>, val weights: Array<ByteArray>, val scales: FloatArray, val bias: FloatArray, val known: List<Set<Int>>) {
    class Guess(val name: String, val sure: Double, val strange: Int)

    fun guess(text: String): Guess? {
        val words = words(text)
        if (words.isEmpty()) return null
        val f = features(words)
        val score = DoubleArray(names.size) { c ->
            var s = 0.0
            for ((i, v) in f) s += weights[c][i] * v
            s * scales[c] + bias[c]
        }
        val top = score.max()
        val sum = score.sumOf { exp(it - top) }
        val best = score.indices.maxBy { score[it] }
        val sure = 1 / sum
        val strange = words.filter { w -> stems(w).none { it in known[best] } && !(w in light && sure >= CLEAR) }
        return Guess(names[best], sure, strange.size)
    }

    fun write(out: DataOutputStream) {
        out.writeInt(names.size)
        for (c in names.indices) {
            out.writeUTF(names[c]); out.writeFloat(scales[c]); out.writeFloat(bias[c]); out.write(weights[c])
            out.writeInt(known[c].size); known[c].sorted().forEach(out::writeInt)
        }
    }

    companion object {
        const val SIZE = 4096
        const val NONE = "-"
        /** Below this the sentence is something the catalog does not have. */
        const val SURE = 0.55

        /** With a surer guess, words that only carry grammar may be new to the command. Verbs that turn something off are not among them. */
        private const val CLEAR = 0.7
        private val light = setOf("al", "gec", "cikar", "indir", "getir", "yap", "git", "gir", "goster", "bak", "ac", "yak", "soyle", "cek", "ver", "almak", "acmak",
            "istiyorum", "istiyom", "neydi", "nedir", "nerede", "kac", "kaci", "kaciydi", "ne", "kadar", "hangi", "hangisi", "sonra", "bugun", "geliyor", "olsun",
            "sayfasi", "sayfasini", "sayfasina", "telefonun", "telefonumun", "sen", "mi", "mu", "cok", "peki", "gelen", "iyice", "olmus", "boyunca", "tamamen", "yeniden", "tekrar", "hala", "tane", "tam", "var", "ye", "yi", "i", "ile", "ederim", "misin", "bakalim", "oldu", "icin", "da", "de")

        private val filler = setOf("lutfen", "bana", "benim", "acaba", "hemen", "simdi", "hadi", "haydi", "bi", "biraz", "azicik", "birazcik",
            "misin", "musun", "misiniz", "musunuz", "canim", "ya", "bir", "asistan", "sorix", "artik", "su", "an", "sana")

        val phone: IntentModel? by lazy {
            IntentModel::class.java.getResourceAsStream("/anlama/model.bin")?.use { read(DataInputStream(it.buffered(1 shl 16))) }
        }

        fun read(input: DataInputStream): IntentModel {
            val n = input.readInt()
            val names = ArrayList<String>(); val weights = ArrayList<ByteArray>(); val known = ArrayList<Set<Int>>()
            val scales = FloatArray(n); val bias = FloatArray(n)
            for (c in 0 until n) {
                names += input.readUTF(); scales[c] = input.readFloat(); bias[c] = input.readFloat()
                weights += ByteArray(SIZE).also(input::readFully)
                known += HashSet<Int>().apply { repeat(input.readInt()) { add(input.readInt()) } }
            }
            return IntentModel(names, weights.toTypedArray(), scales, bias, known)
        }

        /** The examples themselves need no guess. */
        private val exact by lazy {
            Catalog.entries.values.filter { it.kind !in "TP" }.flatMap { e -> e.phrases.map { words(it) to e.id } }.filter { it.first.isNotEmpty() }.toMap()
        }

        /** The catalog command, or null. No word may be left that has nothing to do with it. */
        fun command(text: String): String? {
            exact[words(text)]?.let { return it }
            val g = phone?.guess(text) ?: return null
            return g.name.takeIf { it != NONE && g.sure >= SURE && g.strange == 0 && it in Catalog.entries }
        }

        /** Words without filler. "acar" and "acsana" become "ac", "acma" becomes "!acma" so it never counts as "ac". */
        fun words(text: String): List<String> {
            val all = CommandParser.fold(text).split(" ").filter { it.isNotEmpty() }
            return all.filterIndexed { i, it -> (it !in filler || it == "bir" && all.getOrNull(i + 1).orEmpty().startsWith("dak")) && (it.length > 1 || it[0].isDigit()) }.map { if (refused(it)) "!$it" else Understanding.bare(it) ?: it }
        }

        /** The last words of the examples: "durdur", "cevapla". Their negations must not count as the word itself. */
        private val roots by lazy {
            Catalog.entries.values.flatMap { e -> e.phrases.map { CommandParser.fold(it).substringAfterLast(' ') } }.filter { it.length >= 3 }.toSet()
        }
        private val not = Regex("(.+?)m[ae](y[iu]n([iu]z)?|s[iu]n(ler|lar)?|s[ae]n[ae]|zs[iu]n)?")

        fun refused(word: String) = Understanding.negated(word) || not.matchEntire(word)?.let { it.groupValues[1] in roots } == true

        /** Beginnings that identify a word whatever its ending is. */
        fun stems(w: String): List<Int> = listOf(if (w.length <= 3) "=$w" else if (w[0] == '!') w else w.take(4)).map { it.hashCode() }

        fun features(words: List<String>): Map<Int, Float> {
            val out = HashMap<Int, Float>()
            fun add(s: String, v: Float) { out.merge(Math.floorMod(s.hashCode() * -1640531527 ushr 7, SIZE), v, Float::plus) }
            for ((i, w) in words.withIndex()) {
                add("w$w", 1f)
                add("p" + w.take(4), 1f)
                val padded = "_${w}_"
                for (k in 0..padded.length - 3) add("c" + padded.substring(k, k + 3), 0.35f)
                if (i > 0) add("b" + words[i - 1].take(4) + " " + w.take(4), 0.8f)
            }
            add("n" + minOf(words.size, 6), 0.3f)
            val norm = sqrt(out.values.sumOf { (it * it).toDouble() }).toFloat()
            out.replaceAll { _, v -> v / norm }
            return out
        }
    }
}
