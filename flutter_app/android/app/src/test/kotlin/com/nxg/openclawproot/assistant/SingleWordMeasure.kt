package com.nxg.openclawproot.assistant

import org.json.JSONArray
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Single words of the screen in front, in several voices. Runs only when SORIX_TEK names the folder. */
class SingleWordMeasure {
    private val titles = listOf("Ağ ve internet", "Bağlı cihazlar", "Uygulamalar", "Bildirimler", "Pil", "Depolama", "Ses ve titreşim", "Ekran", "Duvar kağıdı ve stil",
        "Güvenlik ve gizlilik", "Konum", "Parolalar ve hesaplar", "Sistem", "Telefon hakkında")

    @Test fun prepare() {
        val dir = System.getenv("SORIX_TEK"); assumeTrue(dir != null)
        File(dir, "sesler.txt").writeText(File(dir, "cumleler.txt").readLines().filter { it.isNotBlank() }.joinToString("\n") { Pronounce.of("$it.") })
        fun save(name: String, words: List<String>) = File(dir, "gir/$name.json").writeText(if (words.isEmpty()) "" else JSONArray(words.distinct() + "[unk]").toString())
        val now = LocalParser.vocabulary + CommandParser.grammar + LocalParser.spokenForms(titles) + ScreenContext.phrases(titles)
        val narrow = ScreenContext.narrow(titles)
        save("0serbest", emptyList()); save("0serbestiki", emptyList())
        save("1ekran", now); save("1ekraniki", now)
        save("2dar", narrow); save("2dariki", narrow)
        // The one that is really in the app, for a new exam.
        File(dir, "sesler3.txt").writeText(File(dir, "cumleler3.txt").readLines().filter { it.isNotBlank() }.joinToString("\n") { Pronounce.of("$it.") })
        val others = File(dir, "basliklar3.txt").readLines().filter { it.isNotBlank() }
        save("../gir3/0serbest", emptyList())
        save("../gir3/1ekran", LocalParser.vocabulary + CommandParser.grammar + LocalParser.spokenForms(others) + ScreenContext.phrases(others))
        save("../gir3/2dar", ScreenContext.narrow(others))
    }

    /** What the app would do with the hearings, before (without the narrow one) and now. */
    @Test fun decide() {
        val dir = System.getenv("SORIX_TEK"); assumeTrue(dir != null)
        for (part in (System.getenv("SORIX_TEK_SET") ?: "T F").split(" ")) {
            val file = File(dir, "$part.txt").takeIf { it.exists() } ?: continue
            val exam = if (part.endsWith("3")) "3" else ""
            val titles = if (exam == "") titles else File(dir, "basliklar3.txt").readLines().filter { it.isNotBlank() }
            val good = File(dir, "olumlu$exam.txt").readLines().filter { it.isNotBlank() }; val bad = File(dir, "olumsuz$exam.txt").readLines().filter { it.isNotBlank() }
            val heard = HashMap<Pair<String, String>, Pair<String, Double>>()
            for (line in file.readLines()) {
                val p = line.split("\t"); if (p.size < 4) continue
                val parts = p[3].replace("}{", "}\u0000{").split("\u0000").map { org.json.JSONObject(it) }.filter { it.optString("text").isNotBlank() }
                heard[p[0] to p[1].take(3)] = parts.joinToString(" ") { it.getString("text") } to (parts.minOfOrNull(VoiceService::confidence) ?: 0.0)
            }
            for (now in listOf(false, true)) for (where in "abcd") {
                val n = IntArray(5); val odd = mutableListOf<String>()
                for ((i, s) in (good + bad).withIndex()) {
                    fun h(g: String) = heard[g to "%02d%c".format(i + 1, where)] ?: ("" to 0.0)
                    fun sure(g: String) = h(g).let { if (it.second >= 0.6) SecondPass.request(it.first) else "" }
                    val free = SecondPass.request(h("0serbest").first)
                    val steps = SecondPass.understand(SecondPass.Heard(h("0serbest").first, h("1ekran").first, h("1ekran").second >= 0.6), false).steps
                    val hit = if (ScreenContext.yields(steps)) ScreenContext.find(free, sure("1ekran"), ScreenContext.View("x", titles), "", if (now) sure("2dar") else "", if (now) SecondPass.request(h("2dar").first) else null) else null
                    val want = if (i < good.size) ScreenContext.find(s, "", ScreenContext.View("x", titles))?.title else null
                    if (i < good.size) { if (hit?.title == want && hit != null) n[if (hit.sure) 0 else 1]++ else if (hit != null) { n[2]++; odd += "$s>${hit.title}${if (hit.sure) "!" else "?"}" } }
                    else if (hit != null) { n[if (hit.sure) 3 else 4]++; odd += "$s>${hit.title}${if (hit.sure) "!" else "?"}" }
                }
                println("TEK $part ${if (now) "YENI" else "ESKI"} $where dogru=${n[0]} sorar=${n[1]} yanlis=${n[2]} /${good.size} | baska soz: yapar=${n[3]} sorar=${n[4]} /${bad.size} $odd")
            }
        }
    }
}
