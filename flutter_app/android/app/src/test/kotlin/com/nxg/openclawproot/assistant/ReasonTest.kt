package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReasonTest {
    private val lessons = File("../../../mantik/dersler.txt").readLines().map { it.split("|") }

    private fun does(s: String) = Understanding.of(s).steps.singleOrNull()

    @Test fun `everything the model can choose is understood and harmless to ask about`() {
        val lost = lessons.filter { it[0] != "-" && Brain.steps(it[1]).size != 1 }.map { it[1] }
        assertEquals(emptyList<String>(), lost)
        assertEquals("", lessons.single { it[0] == "-" }[1])
        assertEquals(lessons.size, lessons.map { it[0] }.toSet().size)
    }

    @Test fun `what it chooses does what its name says`() {
        val wrong = lessons.filter { it[0] in Catalog.entries }.mapNotNull { (id, words) ->
            val e = Catalog.entries.getValue(id)
            val step = does(words)
            if (step == LocalTask.Run(id) || e.kind == 'W' && step == LocalTask.Web(e.run)) null else "$id: $words -> $step"
        }
        assertEquals(emptyList<String>(), wrong)
        fun device(id: String) = (does(lessons.single { it[0] == id }[1]) as LocalTask.Device).command
        for ((id, action) in mapOf("v.ac" to Action.VOLUME_UP, "v.kis" to Action.VOLUME_DOWN, "parlak.artir" to Action.BRIGHTNESS_UP, "parlak.azalt" to Action.BRIGHTNESS_DOWN,
            "pil" to Action.BATTERY, "goruntu" to Action.SCREENSHOT, "anaekran" to Action.HOME, "geri" to Action.BACK, "kilitle" to Action.LOCK, "saat" to Action.TIME))
            assertEquals(id, action, device(id).action)
        for ((id, action) in mapOf("fener" to Action.TORCH, "wifi" to Action.WIFI, "ucak" to Action.AIRPLANE)) {
            assertEquals(Command(action, true), device("$id.on")); assertEquals(Command(action, false), device("$id.off"))
        }
        assertEquals(LocalTask.Recents, does(lessons.single { it[0] == "sonuyg" }[1]))
    }

    @Test fun `an answer is only taken when it is whole and sure`() {
        assertEquals("feneri aç", Reason.idea("0.812\tfener.on\tfeneri aç")!!.words)
        assertEquals("", Reason.idea("0.900\t-\t")!!.words)
        for (s in listOf("0.440\tfener.on\tfeneri aç", "hazir", "", "0.9\tfener.on")) assertNull(s, Reason.idea(s))
    }

    @Test fun `a sentence is always one line in small letters`() {
        assertEquals("ışık yok istanbul", Reason.clean("  Işık yok,\nİstanbul! "))
        assertTrue(Reason.clean("a".repeat(900)).length <= 160)
    }

    @Test fun `our name opens it once per sentence and only when it stays`() {
        val watch = NameWatch()
        fun opens(vararg partials: String) = partials.count(watch::heard)
        assertEquals(1, opens("", "asistan", "asistan", "asistan merdivende", "asistan merdivende ışık"))
        assertEquals(0, opens("", "asistan", "aslında", "geldi", "asistan", ""))
        assertEquals(1, opens("[unk] asistan", "[unk] asistan geri"))
    }

    @Test fun `names a user really said without a verb`() {
        for (s in listOf("açık uygulamalar", "açılan uygulamalar", "son açılan uygulamalar", "son uygulamalar")) assertEquals(s, LocalTask.Recents, does(s))
        for (s in listOf("öncekine dön", "önceki ekran", "geri")) assertEquals(s, LocalTask.Device(Command(Action.BACK)), does(s))
        assertEquals(LocalTask.Run("vpn"), does("vpn"))
        assertEquals(LocalTask.Run("veritasarrufayar"), does("veri tasarrufu"))
        assertEquals(LocalTask.Run("pilayar"), does("pil bilgileri"))
        assertEquals(LocalTask.Run("arkaplan"), does("açık uygulamaları kapat"))
        assertEquals(LocalTask.Run("onceki"), does("önceki şarkıya dön"))
        assertEquals(does("whatsapp aç"), does("whatsapp uygulamasını aç"))
        assertEquals(LocalTask.Device(Command(Action.BATTERY)), Understanding.appNamed("pil"))
    }

    @Test fun `half sure counts when the results agree`() {
        assertEquals("feneri aç", Reason.idea("0.350\tfener.on\tfeneri aç\tS\t0.300\tmüziği aç\tS\t0.200\tfeneri aç")!!.words)
        assertNull(Reason.idea("0.350\tfener.on\tfeneri aç\tS\t0.300\tmüziği aç"))
        assertNull(Reason.idea("0.250\tfener.on\tfeneri aç\tS\t0.300\tfeneri aç"))
    }

    @Test fun `the notebook only gets firm guesses`() {
        fun firm(s: String) = Reason.thought(s)!!.firm
        assertEquals("feneri aç", firm("0.620\tfener.on\tfeneri aç"))
        assertNull(firm("0.550\tfener.on\tfeneri aç\tS\t0.450\tfeneri aç"))
        assertEquals("müziği aç", firm("0.300\tfener.on\tfeneri aç\tS\t0.560\tmüziği aç"))
        assertNull(firm("0.950\t-\t\tS\t0.600\tmüziği aç"))
    }

    @Test fun `a guess the night no longer makes goes, an answer stays`() {
        val file = java.io.File.createTempFile("defter", ".json").apply { delete() }
        try {
            val book = Notebook(file)
            for (s in listOf("bir", "iki", "üç")) book.idea(s, "feneri aç", "feneri aç", 1)
            book.answer("soz:uc", true)
            book.only(listOf("iki"))
            assertEquals(setOf("soz:iki", "soz:uc"), book.all().map { it.id }.toSet())
        } finally { file.delete() }
    }
}
