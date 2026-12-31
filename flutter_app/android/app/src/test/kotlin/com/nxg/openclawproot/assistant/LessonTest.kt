package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** How far one lesson reaches: the same request in other words, but never its opposite. */
class LessonTest {
    private class Case(val said: String, val means: String, val kind: Char, val lesson: String)
    private enum class Does { NOTHING, ASKS, ACTS, /** Our own rules have a meaning for it already. */ RULES, UNTAUGHT }

    private fun cases(name: String): List<Case> {
        var lesson = "" to ""
        return LessonTest::class.java.getResource("/$name")!!.readText().lines().filter { it.length > 2 && it[0] != '#' }.mapNotNull { l ->
            val rest = l.drop(2).trim()
            if (l[0] == '>') { lesson = rest.substringBefore('|').trim() to rest.substringAfter('|').trim(); null } else Case(rest, lesson.second, l[0], lesson.first)
        }
    }

    private fun does(c: Case): Does {
        val folder = java.nio.file.Files.createTempDirectory("ders").toFile()
        try {
            val b = Brain(folder, { it.run() })
            if (b.teach(c.lesson, c.means) != null) return Does.UNTAUGHT
            if (Brain.known(c.said)) return Does.RULES
            return if (b.recall(c.said) != null || b.same(c.said) != null) Does.ACTS else if (b.near(c.said) != null) Does.ASKS else Does.NOTHING
        } finally { folder.deleteRecursively() }
    }

    private fun measure(name: String): Map<Char, Map<Does, List<Case>>> {
        val all = cases(name).groupBy { it.kind }.mapValues { (_, l) -> l.groupBy(::does) }
        for ((kind, by) in all) for ((d, l) in by) println("OZET $name $kind $d ${l.size}: " + l.joinToString("; ") { "${it.lesson} -> ${it.said}" })
        return all
    }

    @Test fun `one lesson covers the same request and never its opposite`() {
        for (n in listOf("ogrenme-1.txt", "ogrenme-2.txt", "ogrenme-3.txt")) {
            val all = measure(n)
            fun count(kind: Char, vararg what: Does) = what.sumOf { all.getValue(kind)[it].orEmpty().size }
            assertEquals("must be done", 0, count('=', Does.NOTHING, Does.ASKS))
            assertEquals("must never be done or offered", 0, count('!', Does.ACTS, Does.ASKS))
            assertTrue("should be asked about", count('~', Does.ASKS, Does.ACTS) >= 8 * count('~', Does.NOTHING, Does.ASKS, Does.ACTS) / 10)
        }
    }
}
