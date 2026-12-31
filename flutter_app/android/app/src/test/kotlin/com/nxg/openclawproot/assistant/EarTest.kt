package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarTest {
    private fun does(free: String, catalog: String = "", called: Boolean = true) =
        SecondPass.understand(SecondPass.Heard(free, "", false, catalog, catalog.isNotEmpty(), clear = true), false, called = called).steps
    private fun means(s: String) = Understanding.of(s).steps

    @Test fun `the sound is always whole pieces, with room for the last word`() {
        for (n in listOf(0, 1, 16_000, 73_919, 73_920, 73_921, 192_000)) {
            val all = Ear.padded(n)
            assertEquals(4_000, all % 81_920)
            assertTrue(all >= n + 3_200 + 4_800)
        }
        assertEquals(85_920, Ear.padded(73_920))
    }

    @Test fun `the short list may not overrule what the good ear wrote down`() {
        fun both(free: String, screen: String) = SecondPass.understand(SecondPass.Heard("asistan $free", "asistan $screen", true, clear = true), false, called = true).steps
        for (s in listOf("tarayıcıyı aç", "tarayıcı uygulamasını aç")) assertEquals(means("tarayıcıyı aç"), both(s, "feneri aç"))
        assertEquals(listOf(LocalTask.OpenApp("mask")), both("mask aç", "mobil veriyi aç"))
        // One wrong letter is still put right.
        assertEquals(means("feneri aç"), both("seneri aç", "feneri aç"))
    }

    @Test fun `our name is put right and other words are not`() {
        assertEquals("asistan pil", Ear.named(" asistem pil"))
        assertEquals("asistan geri", Ear.named("pakistan geri"))
        assertEquals("asistan", Ear.named("asistan"))
        assertEquals("sistem", Ear.named("sistem"))
        assertEquals("aslında geldim", Ear.named("aslında geldim"))
        assertEquals("", Ear.named(""))
    }

    private val rows = ScreenContext.View(ScreenContext.SETTINGS, listOf("Ağ ve internet", "Pil, %82", "Ekran", "Duvar kağıdı ve stil", "Konum, Kapalı"))

    @Test fun `a title heard letter by letter needs no witness, another sentence is no title`() {
        fun hit(free: String, narrow: String) = ScreenContext.find(free, "", rows, "", narrow, narrow, clear = true)
        assertTrue(hit("ekran", "")!!.sure)
        assertEquals("Konum", hit("konuma gir", "")!!.title)
        assertTrue(ScreenContext.beats(means("konum")))
        assertTrue(!ScreenContext.beats(means("feneri aç")))
        assertNull(hit("yolumu göremiyorum", "konum"))
        assertNull(hit("dur", "duvar kağıdı ve stil"))
        assertEquals("Pil", hit("pis", "pil")!!.title)
        assertNull(hit("konumu kapatma", "konum"))
    }

    @Test fun `without the model somebody else has to listen`() = assertNull(Ear.hear(ByteArray(3200)))

    @Test fun `slips of a real voice are put right`() {
        assertEquals(means("feneri aç"), does("asistan seneri aç"))
        assertEquals(means("feneri kapat"), does("asistan seneri kapat"))
        assertEquals(means("sesi kıs"), does("asistan sesi kız"))
        assertEquals(means("müziği duraklat"), does("asistan müziği durakla"))
        assertEquals(means("konumu kapat"), does("asistan konumu kapattı"))
    }

    @Test fun `nobody called us, so a story is no order`() = assertTrue(does("konumu kapattı", called = false).isEmpty())

    @Test fun `a no stays a no`() {
        for (s in listOf("feneri açma", "seneri açma", "karanlık modu açılma", "ekran ayarlarına açılma", "konumu kapatma", "feneri kapat mı", "ışıklar kapanmasın"))
            assertTrue(s, does("asistan $s", "asistan feneri aç").isEmpty())
    }

    @Test fun `putting slips right starts nothing in everyday talk`() {
        val talk = javaClass.getResourceAsStream("/anlama-tuzak.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.substringBefore("|").trim() }
        assertTrue(talk.size >= 60)
        val done = talk.flatMap { s -> listOf(true, false).filter { does(s, called = it).isNotEmpty() }.map { "$s called=$it ${does(s, called = it)}" } }
        assertEquals(emptyList<String>(), done)
    }

    @Test fun `the closed list may not overrule a whole command`() {
        assertEquals(means("feneri kapat"), does("asistan feneri kapat", "asistan sesleri kapat"))
        assertEquals(means("aşağı kaydır"), does("asistan aşağı kaydır", "asistan ağ kaydı"))
    }

    @Test fun `two sure hearings of the closed list do not beat a different sentence`() {
        val said = Catalog.spokenSet.first()
        val other = SecondPass.Heard("asistan bugün okula gittik mi yoksa", "", false, "asistan $said", true, true, "asistan $said", clear = true)
        assertTrue(!other.agreed)
    }
}
