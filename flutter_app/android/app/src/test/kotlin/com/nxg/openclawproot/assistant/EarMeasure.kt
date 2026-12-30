package com.nxg.openclawproot.assistant

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** What the app does with sentences the new ear wrote down. Lines are "heard, tab, meant". Runs only when SORIX_KULAK names the file. */
class EarMeasure {
    @Test fun decide() {
        val file = System.getenv("SORIX_KULAK"); assumeTrue(file != null)
        val n = HashMap<String, IntArray>()
        for (line in File(file!!).readLines().filter { it.isNotBlank() }) {
            val (set, heard, meant) = line.split("\t")
            fun does(s: String, clear: Boolean) = SecondPass.understand(SecondPass.Heard(s, "", false, clear = clear), false, now = 900, called = true).let { it.steps.toString() + it.ask }
            val want = does(meant, false); val got = does(heard, true)
            val c = n.getOrPut(set) { IntArray(3) }
            c[2]++
            if (got == want) c[0]++ else { if (got != "[]null") c[1]++; println("KULAK $set \"$meant\" $want <- \"$heard\" $got") }
        }
        for ((set, c) in n) println("KULAK OZET $set dogru ${c[0]} yanlis is ${c[1]} / ${c[2]}")
    }
}
