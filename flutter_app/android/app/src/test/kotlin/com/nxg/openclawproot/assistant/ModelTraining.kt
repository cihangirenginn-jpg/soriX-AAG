package com.nxg.openclawproot.assistant

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.DataOutputStream
import java.io.File
import kotlin.math.exp
import kotlin.random.Random

/**
 * Trains the model of [IntentModel] and writes src/main/resources/anlama/model.bin. Runs only when
 * SORIX_TRAIN names a list of Turkish words, one per line. The sentences of the exams are never read here.
 */
class ModelTraining {
    private val random = Random(7)

    /** "karanlik temayi" also as "karanlik tema", "karanlik temaya" and "karanlik temadan". */
    private fun cases(name: String): Triple<String, String, String> {
        if (name.length < 4 || name.last() !in "ıiuü") return Triple(name, name, name)
        val hard = name.last() in "ıu"
        val a = if (hard) "a" else "e"
        val cut = name.dropLast(1)
        val base = when {
            cut.last() == 'y' && cut.dropLast(1).last() in "aeıioöuü" -> cut.dropLast(1)
            cut.last() == 'n' && cut.dropLast(1).last() in "ıiuü" -> cut.dropLast(1)
            cut.last() == 'ğ' -> cut.dropLast(1) + "k"
            else -> cut
        }
        return Triple(base, cut + a, (if (cut.last() == 'y') base else cut) + "d${a}n")
    }

    private fun sentences(e: CatalogEntry): List<String> = e.phrases.flatMap { p ->
        if (p[0] == '+' || p[0] == '-') return@flatMap if (e.id.endsWith(if (p[0] == '+') ".on" else ".off")) List(4) { p.drop(1) } else emptyList()
        val (plain, to, from) = cases(p)
        when {
            e.kind == 'T' && e.id.endsWith(".on") -> listOf("$p aç", "$p aç", "$p başlat", "$p çalıştır", "$p etkinleştir", "$p devreye sok", "$p devreye al",
                "$to geç", "$to al", "$plain açılsın", "$plain açık olsun", "$to dön", "$plain gelsin", "$plain istiyorum", "$p açmak istiyorum", "$plain aç")
            e.kind == 'T' && e.id.endsWith(".off") -> listOf("$p kapat", "$p kapat", "$p durdur", "$p devre dışı bırak", "$p iptal et", "$from çık", "$from çıkar",
                "$plain kapansın", "$plain kapalı olsun", "$plain olmasın", "$plain istemiyorum", "$p kapatmak istiyorum", "$p kaldır", "$plain kapat")
            e.kind == 'T' -> listOf("$plain açık mı", "$plain açık mı", "$plain kapalı mı", "$plain açık mı kapalı mı", "$plain aktif mi", "$plain çalışıyor mu", "$plain durumu ne")
            e.kind == 'P' -> listOf("$p aç", "$p aç", "$p göster", "$to gir", "$to git", "$to bak", "$plain aç", "$plain göster", "$plain nerede", plain, p, "$plain açılsın", "$p açmak istiyorum", "$p görmek istiyorum", "$p bul", "$p istiyorum", "$to gitmek istiyorum", "$to girelim", "$p değiştir")
            else -> listOf(p, p, p, p)
        }
    }

    /** One letter missing or doubled, or another ending: what speech recognition does to a word. */
    private fun worn(words: List<String>): List<String> = words.toMutableList().also { w ->
        val i = w.indices.random(random)
        val s = w[i]
        if (s.length >= 5) w[i] = when (random.nextInt(4)) {
            0 -> s.dropLast(1)
            1 -> s.dropLast(2)
            2 -> s + listOf("i", "u", "n", "a", "e", "ni", "da").random(random)
            else -> s.removeRange(2.coerceAtMost(s.length - 1).let { it..it })
        } else if (w.size > 3) w.removeAt(i)
    }

    /** Which word the voice model should listen for instead of a syllable it does not have. */
    @Test fun syllables() {
        val source = System.getenv("SORIX_TRAIN"); assumeTrue(source != null)
        val words = File(source!!).readLines().map { it.substringBefore(' ') }.toSet()
        val short = words.filter { it.length in 1..4 && it.all(Char::isLetter) && it.count { c -> c in "aeıioöuü" } == 1 }.sortedWith(compareBy({ it.length }, { it }))
        val needed = Catalog.spoken.flatMap { it.split(" ") }.flatMap(Syllables::split).toSortedSet().filter { it !in words }
        File("src/main/resources/anlama/heceler.txt").writeText(needed.joinToString("\n") { s -> "$s=" + short.maxByOrNull { Syllables.alike(s, it) } } + "\n")
        println("EGITIM hece, karsiligi yazilan: ${needed.size}")
    }

    @Test fun train() {
        val source = System.getenv("SORIX_TRAIN")
        assumeTrue(source != null)
        val lexicon = File(source!!).readLines().filter { it.length > 2 }
        val names = Catalog.entries.keys.toList() + IntentModel.NONE
        val none = names.lastIndex
        val data = ArrayList<Pair<List<String>, Int>>()
        val known = List(names.size) { HashSet<Int>() }
        val taken = HashSet<List<String>>()
        for ((c, e) in Catalog.entries.values.withIndex()) {
            val all = sentences(e).map(IntentModel::words).filter { it.isNotEmpty() }
            for (w in all) { data += w to c; taken += w; w.forEach { known[c] += IntentModel.stems(it) } }
            val rare = maxOf(0, 40 - all.size)
            repeat(rare + all.size / 2) { data += worn(all.random(random)) to c }
        }
        val positive = data.map { it.first }
        val heard = File(source).readLines().toSet()
        val mute = Catalog.entries.values.filter { e -> sentences(e).none { s -> s.split(" ").all { it in heard || it == "mi" || it == "mı" } } }.map { it.id }
        println("EGITIM sesle soylenemeyen ${mute.size}: $mute")
        val spoken = Catalog.entries.values.flatMap { e ->
            val all = sentences(e).distinct().filter { s -> s.split(" ").all { it in heard } }
            // Every switch and page in a few forms is enough, the recogniser mixes the words itself.
            val no = all.flatMap { s -> listOf(s + "ma", s + "me") }.filter { it.substringAfterLast(' ') in heard }.take(4)
            all.take(if (e.kind in "TP") 14 else 40) + no
        }.distinct()
        File("src/main/resources/anlama/soylenen.txt").writeText((spoken + listOf("kapatma", "açma", "durdurma", "gösterme", "istemiyorum")).filter { it.split(" ").all { w -> w in heard } }.joinToString("\n"))
        println("EGITIM cumle sayisi, ses icin: ${spoken.size}, soylenemeyen komut: ${Catalog.entries.values.count { e -> sentences(e).none { it in spoken } }}")
        val vocabulary = positive.flatten().distinct()
        fun no(w: List<String>, times: Int = 1) { if (w.isNotEmpty() && w !in taken) repeat(times) { data += w to none } }
        fun word() = IntentModel.words(lexicon.random(random)).firstOrNull() ?: "sey"
        val chatter = javaClass.getResource("/anlama-sohbet.txt")!!.readText().lines().filter { it.isNotBlank() }
        chatter.forEach { no(IntentModel.words(it), 8) }
        CommandParser.grammar.forEach { no(IntentModel.words(it), 2) }
        vocabulary.forEach { no(listOf(it), 2) }
        repeat(3000) { no(List(random.nextInt(1, 6)) { word() }) }
        repeat(4000) { no(List(random.nextInt(2, 5)) { vocabulary.random(random) }) }
        repeat(3000) { no(positive.random(random).toMutableList().also { w -> w[w.indices.random(random)] = word(); if (random.nextBoolean()) w += word() }) }
        repeat(800) { no(listOf(word(), "ac")); no(listOf(word(), "kapat")) }

        val size = IntentModel.SIZE
        val w = Array(names.size) { FloatArray(size) }
        val b = FloatArray(names.size)
        val x = data.map { (s, c) -> IntentModel.features(s).let { f -> Triple(f.keys.toIntArray(), f.values.toFloatArray(), c) } }.toMutableList()
        val epochs = 14
        val p = DoubleArray(names.size)
        for (epoch in 0 until epochs) {
            x.shuffle(random)
            val rate = 3f * (1 - epoch / epochs.toFloat())
            var loss = 0.0
            for ((ix, v, gold) in x) {
                var top = Double.NEGATIVE_INFINITY
                for (c in names.indices) { var s = b[c]; val wc = w[c]; for (k in ix.indices) s += wc[ix[k]] * v[k]; p[c] = s.toDouble(); if (s > top) top = s.toDouble() }
                var sum = 0.0
                for (c in p.indices) { p[c] = exp(p[c] - top); sum += p[c] }
                for (c in p.indices) {
                    val g = (p[c] / sum - if (c == gold) 1 else 0).toFloat()
                    if (c == gold) loss -= Math.log(p[c] / sum + 1e-12)
                    if (g < 0.0005f && g > -0.0005f) continue
                    val step = rate * g; val wc = w[c]
                    for (k in ix.indices) wc[ix[k]] -= step * v[k]
                    b[c] -= step * 0.05f
                }
            }
            println("EGITIM tur ${epoch + 1} hata ${"%.4f".format(loss / x.size)}")
        }
        val scales = FloatArray(names.size) { c -> (w[c].maxOf { kotlin.math.abs(it) } / 127f).coerceAtLeast(1e-6f) }
        val small = Array(names.size) { c -> ByteArray(size) { i -> Math.round(w[c][i] / scales[c]).toByte() } }
        val model = IntentModel(names, small, scales, b, known)
        DataOutputStream(File("src/main/resources/anlama/model.bin").outputStream().buffered()).use(model::write)
        println("EGITIM cumle ${data.size}, olumlu ${data.count { it.second != none }}, sinif ${names.size}")
    }
}
