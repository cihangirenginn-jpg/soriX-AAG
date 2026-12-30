package com.nxg.openclawproot.assistant

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Measures the screen context with recorded sentences. Runs only when SORIX_BAGLAM names the folder. */
class ContextMeasure {
    private val titles = listOf("Ağ ve internet", "Bağlı cihazlar", "Uygulamalar", "Bildirimler", "Pil", "Depolama", "Ses ve titreşim", "Ekran", "Duvar kağıdı ve stil",
        "Güvenlik ve gizlilik", "Konum", "Parolalar ve hesaplar", "Sistem", "Telefon hakkında")

    @Test fun measure() {
        val dir = System.getenv("SORIX_BAGLAM"); assumeTrue(dir != null)
        val words = LocalParser.vocabulary + CommandParser.grammar + LocalParser.spokenForms(titles)
        File(dir, "gir/3eski.json").writeText(JSONArray(words + "[unk]").toString())
        File(dir, "gir/4yeni.json").writeText(JSONArray(words + ScreenContext.phrases(titles) + "[unk]").toString())
        val said = File(dir, "cumleler.txt").readLines()
        for (set in listOf("wav", "zor")) {
            val file = File(dir, "$set.txt").takeIf { it.exists() } ?: continue
            val heard = HashMap<Pair<String, String>, Pair<String, Double>>()
            for (line in file.readLines()) {
                val p = line.split("\t"); if (p.size < 4) continue
                val parts = p[3].split(Regex("(?<=\\})(?=\\{ )")).map(::JSONObject).filter { it.optString("text").isNotBlank() }
                heard[p[0] to p[1]] = parts.joinToString(" ") { it.getString("text") } to (parts.minOfOrNull(VoiceService::confidence) ?: 1.0)
            }
            for ((i, s) in said.withIndex()) {
                val w = "%02d.wav".format(i + 1); fun h(g: String) = heard[g to w] ?: ("" to 0.0)
                fun all(g: String) = SecondPass.Heard(h("0serbest").first, h(g).first, h(g).second >= 0.7, h("1katalog").first, h("1katalog").second >= 0.7, syllables = SecondPass.request(h("2hece").first))
                fun act(x: SecondPass.Heard, context: Boolean): String {
                    val steps = SecondPass.understand(x, false).steps; val free = SecondPass.request(x.free)
                    val hit = if (context && ScreenContext.yields(steps)) ScreenContext.find(free, if (x.sure) SecondPass.request(x.screen) else "", ScreenContext.View(ScreenContext.SETTINGS, titles), if (x.catalogSure) SecondPass.request(x.catalog) else "") else null
                    val page = if (context) ScreenContext.page(free) else emptyList()
                    if (hit?.sure == true) return "DOKUN ${hit.title}"
                    if (steps.isEmpty() && page.isNotEmpty()) return "SAYFA $page"
                    if (steps.isNotEmpty()) return "$steps"
                    val sound = SecondPass.bySound(x)
                    return if (sound?.second == true) "${sound.first.steps}" else if (hit != null) "SOR ${hit.title}" else sound?.let { "SOR ${it.first.text}" } ?: "-"
                }
                println("BAGLAM $set | $s | ${h("0serbest").first.removePrefix("asistan ")} | ESKI ${act(all("3eski"), false)} | YENI ${act(all("4yeni"), true)}")
            }
        }
    }
}
