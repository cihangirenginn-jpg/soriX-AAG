package com.nxg.openclawproot.assistant

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MemoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { folder.root.resolve("hafiza.json") }

    @Test fun notesSurviveARestart() {
        assertTrue(Memory(file).add("  Ankara'da   yaşıyor ").ok)
        assertEquals(listOf("Ankara'da yaşıyor"), Memory(file).all())
        assertEquals("1. Ankara'da yaşıyor", Memory(file).describe())
    }

    @Test fun refusesSecretsAndLongTexts() {
        val memory = Memory(file)
        for (s in listOf("", "Wifi şifresi kedi", "Kartım 4111 1111 1111 1111", "Numaram 0532 000 00 00", "a".repeat(201))) {
            assertFalse(s, memory.add(s).ok)
        }
        assertTrue(memory.add("Alarmı genelde 07:30 için kurar").ok)
        assertTrue(memory.add("Doğum günüm 15.03.1990").ok)
        assertTrue(memory.add("Sınav 2026-06-15").ok)
        assertEquals(3, memory.all().size)
    }

    @Test fun theSameNoteIsKeptOnce() {
        val memory = Memory(file)
        memory.add("Çayı şekersiz içer"); memory.add("çayı ŞEKERSİZ içer")
        assertEquals(1, memory.all().size)
    }

    @Test fun removesOnlyTheExpectedNote() {
        val memory = Memory(file)
        memory.add("bir"); memory.add("iki")
        assertFalse(memory.remove(3).ok)
        assertFalse(memory.remove(1, "iki").ok)
        assertTrue(memory.remove(1, "bir").ok)
        assertEquals(listOf("iki"), Memory(file).all())
        assertFalse(memory.remove("bir").ok)
        assertTrue(memory.remove("iki").ok)
    }

    @Test fun stopsWhenFullAndSurvivesABrokenFile() {
        file.writeText("{bozuk")
        val memory = Memory(file)
        assertTrue(memory.all().isEmpty())
        repeat(Memory.MAX_NOTES) { assertTrue(memory.add("not $it").ok) }
        assertFalse(memory.add("fazla").ok)
    }
}
