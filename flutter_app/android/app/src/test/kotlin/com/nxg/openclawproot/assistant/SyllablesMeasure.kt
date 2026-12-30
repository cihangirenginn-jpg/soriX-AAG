package com.nxg.openclawproot.assistant

import java.io.File
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Compares ways to listen, on real output of the voice model. Only runs with SORIX_HECE set to a folder. */
class SyllablesMeasure {
    @Test fun compare() {
        val dir = System.getenv("SORIX_HECE").orEmpty(); assumeTrue(dir.isNotEmpty())
        File("$dir/uygulama.json").writeText(org.json.JSONArray(Syllables.grammar + "[unk]").toString())
        val want = listOf("a" to 5, "b" to 6, "d" to 7).associate { (k, n) -> k to File("$dir/../ses-testi$n/beklenen.txt").readLines().map { it.split("|") } }
        fun ids(steps: List<LocalTask>) = steps.joinToString(";") { s -> when (s) {
            is LocalTask.Run -> s.id
            is LocalTask.Web -> Catalog.entries.values.firstOrNull { it.kind == 'W' && it.run == s.text }?.id ?: "WEB"
            else -> s.toString()
        } }.ifEmpty { "-" }
        for (set in listOf("wav", "zor")) {
            val file = File("$dir/$set.txt"); if (!file.exists()) continue
            val by = (file.readLines().filter { !it.startsWith("3hece") } + File("$dir/${set}2.txt").readLines()).filter { it.count { c -> c == '\t' } >= 3 }.groupBy({ it.split("\t")[1] }) { l ->
                val p = l.split("\t", limit = 4)
                val parts = p[3].replace("}{", "}\u0000{").split("\u0000").map { JSONObject(it) }.filter { it.optString("text").isNotBlank() }
                Triple(p[0], parts.joinToString(" ") { it.optString("text") }, parts.minOfOrNull { VoiceService.confidence(it) } ?: 0.0)
            }.filterValues { it.size == 5 }
            class Row(val part: String, val goal: String, val now: String, val m: Syllables.Match?, val sure: Boolean)
            val out = by.map { (name, rows) ->
                val id = name.removePrefix("z"); val (text, goal) = want[id.take(1)]!![id.substring(1, 3).toInt() - 1]
                val r = rows.associateBy { it.first }
                fun of(g: String) = SecondPass.request(r[g]!!.second)
                val heard = SecondPass.Heard(r["0serbest"]!!.second, "", false, r["1katalog"]!!.second, r["1katalog"]!!.third >= 0.6, syllables = of("3hececumle"))
                val now = ids(SecondPass.understand(heard, false).steps)
                val sound = if (now == "-") SecondPass.bySound(heard) else null
                val m = sound?.first
                println("HECE $set $id [$text] ${of("1katalog")} / ${of("0serbest")} / ${of("3hececumle")} => ${m?.text} ${"%.2f %.2f %.2f".format(m?.alike ?: 0.0, m?.lead ?: 0.0, m?.second ?: 0.0)} ${if (m?.let { ids(it.steps) } == goal) "+" else "X"} ${sound?.second} simdi=$now istenen=$goal")
                Row(id.take(1), goal, now, m, sound?.second == true)
            }
            for (part in listOf("a", "b", "d")) {
                val v = out.filter { it.part == part }; val empty = v.filter { it.now == "-" }
                println("HECE-OZET $set $part simdi dogru=${v.count { it.now == it.goal }}/${v.size} yanlis=${v.count { it.now != "-" && it.now != it.goal }} bos=${empty.size} (bos kalmali ${empty.count { it.goal == "-" }})")
                for (sure in listOf(true, false)) empty.filter { it.m != null && it.sure == sure }.let { v ->
                    println("HECE-OZET    ${if (sure) "yapar" else "sorar"}: dogru=${v.count { ids(it.m!!.steps) == it.goal }} yanlis=${v.count { ids(it.m!!.steps) != it.goal }}") }
            }
        }
    }
}
