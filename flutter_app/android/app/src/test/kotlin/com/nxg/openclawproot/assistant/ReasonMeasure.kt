package com.nxg.openclawproot.assistant

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** What the rules do with the exams of the language model, which only gets what they leave over. */
class ReasonMeasure {
    @Test fun `the exams without the model`() {
        assumeTrue(System.getenv("SORIX_MANTIK") != null)
        val words = File("../../../mantik/dersler.txt").readLines().map { it.split("|") }.associate { it[0] to it[1] }
        File(System.getenv("SORIX_MANTIK")!!).printWriter().use { out ->
            for (n in 1..3) for (line in File("../../../mantik/sinav$n.txt").readLines()) {
                val (said, ids) = line.split("|")
                val m = Understanding.of(said)
                val right = ids.split(";").any { id -> words[id].orEmpty().let { it.isNotEmpty() && Understanding.of(it).steps == m.steps } }
                out.println("$n|$said|$ids|" + if (m.steps.isEmpty()) if (m.ask != null) "soru ${m.ask}" else "-" else (if (right) "dogru " else "yanlis ") + m.steps)
            }
        }
    }
}
