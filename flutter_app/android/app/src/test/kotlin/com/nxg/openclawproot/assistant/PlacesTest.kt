package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** With the settings of a real phone (LineageOS 22.2, Turkish), written down by the same rules that read them there. */
class PlacesTest {
    companion object {
        private fun lines(name: String) = PlacesTest::class.java.getResourceAsStream("/$name")!!.bufferedReader().readLines().filter { it.isNotBlank() }.map { it.split("\t") }
        internal val index by lazy {
            val pages = mutableListOf<Page>(); val sheets = mutableListOf<Sheet>(); var rows = mutableListOf<Row>()
            fun String.some() = ifEmpty { null }
            for (l in lines("ayarlar.tsv")) when (l[0]) {
                "A" -> pages += Page(l[1], l[2], l[3].some())
                "S" -> { rows = mutableListOf(); sheets += Sheet(l[1], l[2].some(), rows) }
                else -> rows += Row(l[1], l[2], l[3].some(), l[4].some(), l[5].some())
            }
            Places.Index(Places.build(pages, sheets))
        }
    }

    private fun first(said: String) = index.find(said).first().place

    @Test fun `rows are found by their name and by the words android gives them`() {
        assertTrue("${index.places.size}", index.places.size > 700)
        first("android sürümüm kaç").let { assertEquals("Android sürümü › Telefon hakkında", it.name); assertTrue(it.activity.endsWith("MyDeviceInfoActivity")) }
        // "Büyütme" carries the word "yakınlaştırma".
        assertTrue(index.find("yakınlaştırma").any { it.place.title == "Büyütme" })
        assertEquals(emptyList<Places.Hit>(), index.find("kediye mama ver"))
        assertEquals(emptyList<Places.Hit>(), index.find("aç"))
    }

    @Test fun `every place has its own name and finds its way back`() {
        for (p in index.places) assertEquals(p.activity, index.named(p.name)?.activity)
        val c = Places.choice(first("gizli dns"))
        assertEquals(c.steps, Brain.steps(c.means))
        assertTrue(FollowUp.allows(c.steps))
        assertNull(Places.lesson("feneri aç"))
    }

    @Test fun `only a title said out loud is opened without a question`() {
        assertEquals("Haftanın ilk günü", Places.clear(index.find("haftanın ilk günü"))?.title)
        assertNull(Places.clear(index.find("duvar kağıdını değiştirmek istiyorum")))
        for (l in lines("ayar-sozleri.tsv")) if (l[0] == "sohbet") assertNull(l[1], Places.clear(index.find(l[1])))
    }

    @Test fun `a page of the settings is more than the settings`() {
        fun named(s: String) = Places.named(s, Understanding.of(s).steps)
        assertTrue(named("geliştirici ayarlarına gir"))
        for (s in listOf("ayarları aç", "ayarlara gir", "telefonun ayarlarını aç", "feneri aç")) assertTrue(s, !named(s))
    }

    @Test fun `an app that was heard badly`() {
        val apps = listOf("Magisk", "Müzik", "Kişiler", "WhatsApp", "Saat", "Takvim", "Dosyalar", "Galeri", "AudioFX")
        assertEquals("Magisk", Places.app("mali sk", apps))
        assertEquals("Magisk", Places.app("mask", apps))
        for (s in listOf("zili", "kapıyı", "uygulamasını", "telegram")) assertNull(s, Places.app(s, apps))
    }

    @Test fun `what was chosen is learned`() {
        val folder = java.nio.file.Files.createTempDirectory("yer").toFile()
        try {
            val brain = Brain(folder, { it.run() })
            assertNull(brain.teach("mask aç", "Magisk uygulamasını aç"))
            assertEquals(listOf(LocalTask.OpenApp("magisk")), Brain.steps(brain.recall("mask aç")!!.means))
            val dns = Places.choice(first("gizli dns"))
            assertNull(brain.teach("reklamlar canımı sıkıyor", dns.means))
            // It is still there after a restart.
            assertEquals(dns.steps, Brain.steps(Brain(folder, { it.run() }).recall("reklamlar canımı sıkıyor")!!.means))
            brain.wrong("ekran yorgun", dns.means)
            assertTrue(brain.isRefused("ekran yorgun", dns.means))
        } finally { folder.deleteRecursively() }
    }

    @Test fun `the answer to several choices`() {
        val c = listOf("Pil", "Koyu tema", "Gizli DNS › Ağ ve internet").map { Choice(it, it, emptyList()) }
        for ((said, i) in listOf("bir" to 0, "iki" to 1, "ikinci" to 1, "ikincisi" to 1, "üçüncüsü" to 2, "üç numara" to 2, "gizli dns" to 2, "koyu tema" to 1)) assertEquals(said, c[i], Places.pick(said, c))
        for (said in listOf("dört", "feneri aç", "", "sesi kıs")) assertNull(said, Places.pick(said, c))
        assertEquals("Hangisi? Bir: Pil. İki: Koyu tema. Üç: Gizli DNS, Ağ ve internet.", Places.question(c))
    }

    @Test fun `the model and the search share the question`() {
        val does = Choice("pil kaç", "pil kaç", emptyList())
        val hits = index.find("ekran zaman aşımı")
        fun offer(sure: Double, words: String, h: List<Places.Hit> = hits) = Places.offer(Reason.Idea(sure, words), does.takeIf { words != "" }, h, false).map { it.shown }
        assertEquals(listOf("pil kaç"), offer(0.95, "pil kaç"))
        assertEquals("pil kaç", offer(0.75, "pil kaç").first())
        assertEquals("pil kaç", offer(0.5, "pil kaç").last())
        assertEquals(emptyList<String>(), offer(0.99, "", index.find("toplantı kaçta")))
        assertEquals(emptyList<Choice>(), Places.offer(null, null, emptyList(), false))
    }

    /** What the user would be shown. The model's answers were written down on the computer. */
    @Test fun `sentences nobody planned for`() {
        val n = HashMap<String, IntArray>()
        for (l in lines("ayar-sozleri.tsv")) {
            val thought = Reason.thought(l.drop(3).joinToString("\t"))
            val idea = thought?.idea
            val more = thought?.fitting().orEmpty().map { Choice(it, it, Brain.steps(it)) }
            val does = idea?.let { i -> Brain.steps(i.words).takeIf { it.isNotEmpty() }?.let { Choice(i.words, i.words, it) } }
            val hits = index.find(l[1], 6)
            val shown = Places.clear(hits)?.let { listOf(Places.choice(it)) } ?: Places.offer(idea, does, hits, false, more)
            val c = n.getOrPut(l[0]) { IntArray(4) }
            val right = l[2].isNotEmpty() && shown.any { Regex(CommandParser.fold(l[2].replace('|', 'X')).replace("x", "|")).containsMatchIn(CommandParser.fold(it.shown)) }
            c[0]++; if (right) c[1]++; if (shown.isNotEmpty()) c[2]++; if (Places.clear(hits) != null) c[3]++
            println("YER ${l[0]} [bugün: ${Understanding.of(l[1]).steps.ifEmpty { does?.shown ?: "-" }}] ${if (right) "+" else if (shown.isEmpty()) "." else "-"} ${l[1]} => ${shown.map { it.shown }}")
        }
        for ((k, c) in n) println("YER OZET $k toplam ${c[0]} dogrusu var ${c[1]} soruldu ${c[2]} sormadan ${c[3]}")
        assertTrue(n.getValue("yeni")[1] >= 24)
        assertTrue(n.getValue("eski")[1] >= 15)
        assertTrue(n.getValue("sohbet")[2] <= 7)
    }

    @Test fun `the settings themselves are no page of them`() {
        for (s in listOf("ayarları aç", "ayarlar uygulamasını aç", "ayarlara gir")) assertEquals(s, false, Places.named(s, Understanding.of(s).steps))
    }
}
