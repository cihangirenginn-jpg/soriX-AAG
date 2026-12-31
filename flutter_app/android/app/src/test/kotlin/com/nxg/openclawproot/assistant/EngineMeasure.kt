package com.nxg.openclawproot.assistant

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * What the user would get for the sentences of the exams: the rules first, then the model, the
 * results and the search in the settings together. SORIX_MOTOR is a folder with one file for each
 * exam, every line the line of the exam, a tab, and what the program answered.
 */
class EngineMeasure {
    private val says = (File("../../../mantik/dersler.txt").readLines() + File("../../../mantik/sonuclar.txt").readLines()).map { it.split("|") }.groupBy({ it[0] }, { Understanding.of(it[1]).steps })

    @Test fun `the whole way of a sentence`() {
        val folder = System.getenv("SORIX_MOTOR"); assumeTrue(folder != null)
        for (f in File(folder!!).listFiles { f -> f.name.endsWith(".tsv") }!!.sorted()) {
            var wanted = 0; var right = 0; var first = 0; var wrongOnly = 0; var done = 0; var chat = 0; var asked = 0; var acted = 0
            val misses = mutableListOf<String>()
            for (line in f.readLines().filter { it.isNotBlank() }) {
                val (exam, answer) = line.split("\t", limit = 2)
                val (said, ids) = exam.split("|")
                val ok = ids.split(";").flatMap { says[it].orEmpty() }
                val m = Understanding.of(said)
                val named = Places.named(said, m.steps) || m.steps.singleOrNull() is LocalTask.OpenApp
                val direct = m.steps.isNotEmpty() && !named
                val thought = Reason.thought(answer)
                val choices = if (direct || m.ask != null) emptyList() else {
                    val does = thought?.idea?.let { i -> Brain.steps(i.words).takeIf { it.isNotEmpty() && !Kin.astray(said, i.words) }?.let { Choice(i.words, i.words, it) } }
                    val hits = if (Understanding.refuses(said)) emptyList() else PlacesTest.index.find(said, 2 * Places.MOST)
                    val fitting = thought?.fitting(false).orEmpty().filter { !Kin.astray(said, it) }.mapNotNull { w -> Brain.steps(w).takeIf { it.isNotEmpty() }?.let { Choice(w, w, it) } }
                    Places.clear(hits)?.let { listOf(Places.choice(it)) } ?: Places.offer(thought?.idea, does, hits, false, fitting)
                }
                val shown = if (direct) "YAPTI ${m.steps}" else if (m.ask != null) "KONU ${m.ask}" else choices.joinToString(" / ") { it.shown }
                if (ids.startsWith("-")) {
                    chat++
                    if (direct) acted++
                    if (direct || shown.isNotEmpty()) { asked++; misses += "  sohbet: $said => $shown" }
                } else {
                    wanted++
                    val good = if (direct) m.steps in ok else choices.any { it.steps in ok }
                    if (good) right++ else misses += "  istek: $said ($ids) => $shown | ${answer.split("\t").take(2)}"
                    if (direct && m.steps in ok || choices.firstOrNull()?.steps.let { it != null && it in ok }) first++
                    if (direct) done++
                    if (!good && shown.isNotEmpty()) wrongOnly++
                }
            }
            println("MOTOR ${f.name}: istek $wanted, dogru $right (ilk sirada $first), yanlis soru $wrongOnly, cevapsiz ${wanted - right - wrongOnly}, dogrudan $done | sohbet $chat, gereksiz $asked (yapti $acted)")
            if (System.getenv("SORIX_AYRINTI") == f.name.removeSuffix(".tsv")) misses.forEach { println("MOTOR $it") }
        }
    }
}
