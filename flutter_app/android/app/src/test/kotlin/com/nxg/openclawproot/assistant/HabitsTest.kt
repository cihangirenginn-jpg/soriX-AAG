package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class HabitsTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    /** A Wednesday. */
    private val today = LocalDate.of(2026, 12, 30)
    private fun at(back: Int, h: Int, m: Int) = today.minusDays(back.toLong()).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val now = at(0, 12, 0)
    private fun find(events: List<Seen>) = Habits.find(events, now, zone)
    /** Something every day, so the days count as watched. */
    private fun ordinary(days: Int) = (1..days).flatMap { d -> listOf(Seen(at(d, 10 + d * 7 % 9, d * 13 % 60), "app:Saat")) }

    @Test fun `a habit is said in plain words with its time`() {
        val h = find(ordinary(12) + (1..10).map { Seen(at(it, 23, 25 + it % 7), "parlak-", 18 + it % 4) }).single { it.id == "parlak-" }
        assertEquals("Her gün 23.30 gibi parlaklığı kısıyorsun. 10 kez gördüm, epey eminim.", h.text)
        assertEquals("parlaklığı yüzde 20 yap", h.does)
        assertEquals(Command(Action.BRIGHTNESS_SET, percent = 20), (Brain.steps(h.does).single() as LocalTask.Device).command)
        assertTrue(Notebook.harmless(h.does))
    }

    @Test fun `three times is chance`() = assertEquals(emptyList<Habit>(), find(ordinary(3) + (1..3).map { Seen(at(it, 23, 30), "parlak-", 20) }))

    @Test fun `working days and weekends are told apart`() {
        val work = (1..20).filter { today.minusDays(it.toLong()).dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }
        val h = find(ordinary(20) + work.map { Seen(at(it, 7, 40), "app:Harita") }).single { it.id == "app:Harita" }
        assertEquals(Habit.Days.WORK, h.days)
        assertTrue(h.text, h.text.startsWith("Hafta içi 07.40 gibi Harita uygulamasını açıyorsun."))
    }

    @Test fun `an app that is opened all day has no hour`() {
        val all = (1..14).flatMap { d -> (8..23).map { Seen(at(d, it, (d * 11 + it * 7) % 60), "app:WhatsApp") } }
        assertEquals(emptyList<String>(), find(all).map { it.text })
    }

    @Test fun `no habit in a life without one`() {
        val r = java.util.Random(7)
        var wrong = 0
        repeat(20) {
            val all = (1..21).flatMap { d -> List(25) { Seen(at(d, 8 + r.nextInt(16), r.nextInt(60)), "app:" + "ABCDEFGH"[r.nextInt(8)]) } }
            wrong += find(all).size
        }
        assertTrue("$wrong", wrong <= 3)
    }

    @Test fun `past midnight is still the same evening`() {
        val h = find(ordinary(12) + (1..9).map { if (it % 2 == 0) Seen(at(it, 23, 50), "ses-", 10) else Seen(at(it - 1, 0, 10), "ses-", 10) }).single { it.id == "ses-" }
        assertTrue(h.times >= 8)
        assertTrue(h.text, h.minute >= 1420 || h.minute <= 20)
    }

    @Test fun `an old habit fades`() {
        val h = find(ordinary(20) + (8..20).map { Seen(at(it, 21, 0), "app:Radyo") }).singleOrNull { it.id == "app:Radyo" }
        assertTrue(h!!.fading)
        assertTrue(h.text, h.text.startsWith("Eskiden 21.00"))
    }

    @Test fun `headphones and music belong together`() {
        val events = (1..8).flatMap { d -> at(d, 9 + d, 5 * d).let { listOf(Seen(it, "kulak+"), Seen(it + 60_000, "app:Müzik")) } }
        val h = find(ordinary(10) + events).single { it.id == "kulak+>app:Müzik" }
        assertEquals("Kulaklık takınca Müzik uygulamasını açıyorsun. 8 kez gördüm, epey eminim.", h.text)
        assertEquals(-1, h.minute)
    }

    private fun <T> book(test: (Notebook, java.io.File) -> T): T {
        val folder = java.nio.file.Files.createTempDirectory("defter").toFile()
        try { return test(Notebook(java.io.File(folder, "defter.json")), folder) } finally { folder.deleteRecursively() }
    }
    private fun habit(id: String, times: Int = 6, does: String = "parlaklığı yüzde 20 yap", minute: Int = 1410) = Habit(id, "Her gün $id", times, 0.9, does, minute, Habit.Days.ALL)

    @Test fun `what the user said about a guess outlives the next night`() = book { b, folder ->
        b.habits(listOf(habit("a"), habit("b"), habit("c")), 1)
        b.answer("a", true); b.answer("b", false)
        assertTrue(b.alone("a", true)!!.alone)
        assertFalse("only approved ones", b.alone("c", true)!!.alone)
        val again = Notebook(java.io.File(folder, "defter.json"))
        again.habits(listOf(habit("a", 7), habit("b", 7)), 2)
        assertEquals(listOf("a"), again.shown().map { it.id })
        assertTrue(again.shown().single().alone)
        // Not seen any more: it stays readable, but is no longer done.
        again.habits(emptyList(), 3)
        again.shown().single().let { assertTrue(it.fading); assertFalse(it.alone) }
    }

    @Test fun `one question at a time and never twice`() = book { b, _ ->
        b.habits(listOf(habit("a", 5), habit("b", 9)), 1)
        assertEquals("b", b.question()?.id)
        assertEquals("a", b.question()?.id)
        assertNull(b.question())
        assertTrue(b.answer("hakkımda ne biliyorsun")!!.startsWith("2 şey"))
        assertNull(b.answer("feneri aç"))
    }

    @Test fun `only small and harmless things are ever done alone`() {
        for (s in listOf("parlaklığı yüzde 20 yap", "sesi yüzde 10 yap", "gece ışığını aç")) assertTrue(s, Notebook.harmless(s))
        for (s in listOf("Müzik uygulamasını aç", "telefonu kapat", "son haberler", "", "ayar: Pil")) assertFalse(s, Notebook.harmless(s))
    }

    @Test fun `the alarm of a habit knows its days`() {
        fun e(minute: Int, days: String) = Notebook.Entry("x", Notebook.HABIT, "", "sesi kıs", minute = minute, days = days)
        val wed = LocalDateTime.of(2026, 12, 30, 12, 0)
        assertEquals(690L, Night.wait(e(1410, "ALL"), wed))
        assertEquals(690L + 3 * 1440, Night.wait(e(1410, "REST"), wed))
        // Half past midnight on Saturday is still Friday evening.
        assertEquals(LocalDateTime.of(2027, 1, 2, 0, 30), LocalDateTime.of(2027, 1, 1, 12, 0).plusMinutes(Night.wait(e(30, "WORK"), LocalDateTime.of(2027, 1, 1, 12, 0))!!))
        assertEquals(1, Night.dueNow(listOf(e(1410, "ALL"), e(1300, "ALL")), LocalDateTime.of(2026, 12, 30, 23, 33)).size)
        assertEquals(0, Night.dueNow(listOf(e(1410, "ALL")), LocalDateTime.of(2026, 12, 30, 23, 58)).size)
    }

    @Test fun `the trail forgets and can be told to forget`() {
        val file = java.io.File.createTempFile("iz-", ".jsonl")
        try {
            val t = Trail(file)
            t.add(listOf(Seen(at(50, 9, 0), "app:A"), Seen(at(1, 9, 0), "app:A"), Seen(at(1, 9, 0), "app:A"), Seen(at(1, 9, 1), "parlak-", 20)))
            assertEquals(3, t.all().size)
            t.tidy(now)
            assertEquals(2, Trail(file).all().size)
            t.drop { it.startsWith("app:") }
            assertEquals(listOf(20), Trail(file).all().map { it.value })
        } finally { file.delete() }
    }
}
