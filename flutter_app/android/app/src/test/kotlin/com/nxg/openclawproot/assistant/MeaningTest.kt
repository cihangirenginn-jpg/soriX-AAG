package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Understanding by the result of a job, and what the user's own lessons become. */
class MeaningTest {
    private val results = File("../../../mantik/sonuclar.txt").readLines().map { it.split("|") }
    private val jobs = Mine.jobs(File("../../../mantik/dersler.txt").readLines().map { it.split("|").take(2).joinToString("|") })

    @Test fun `every job with a result can be done and is harmless to offer`() {
        val lost = results.filter { r -> r.size != 3 || Brain.steps(r[1]).size != 1 }.map { it.joinToString("|") }
        assertEquals(emptyList<String>(), lost)
        assertEquals(LocalTask.Open(Use.PHONE), Brain.steps("telefon uygulamasını aç").single())
    }

    private fun thought(s: String) = Reason.thought(s)!!

    @Test fun `results are offered when nobody taught the sentence`() {
        val t = thought("0.330\t-\t\tS\t0.47\twhatsapp aç\tS\t0.46\tkamerayı aç\tS\t0.29\tbildirimleri göster")
        assertEquals(listOf("whatsapp aç", "kamerayı aç"), t.fitting())
        assertNull(t.idea)
        // Surely only talk.
        assertEquals(emptyList<String>(), thought("0.97\t-\t\tS\t0.57\tuygulama mağazasını aç").fitting())
        assertEquals(emptyList<String>(), thought("0.30\tsaat\tsaat kaç\tS\t0.20\tharitayı aç").fitting())
        // Something already sounded like a command.
        assertEquals(emptyList<String>(), thought("0.30\tsaat\tsaat kaç\tS\t0.40\tharitayı aç").fitting(heard = true))
    }

    @Test fun `the user's own sentence comes first, even when it looks like talk`() {
        val t = thought("0.95\t-\t\tH\t0.62\tkamerayı aç\tS\t0.40\tsaat kaç")
        assertEquals(listOf("kamerayı aç"), t.fitting())
        assertEquals(emptyList<String>(), thought("0.95\t-\t\tH\t0.42\tkamerayı aç").fitting())
        assertNull(Reason.thought("0.95\t-"))
        assertNull(Reason.thought("hazir"))
    }

    @Test fun `lessons are written for the program in its own words`() {
        val lines = Mine.lines(listOf(Brain.Lesson("Bodrumda ışık yok!", "ışığı yak"), Brain.Lesson("reklamlar bıktırdı", "ayar: Gizli DNS › Ağ ve internet"), Brain.Lesson("bozuk", "böyle bir iş yok ki")), jobs)
        assertEquals(listOf("bodrumda ışık yok\tışığı yak\tfeneri aç", "reklamlar bıktırdı\tayar: Gizli DNS › Ağ ve internet\tayar: Gizli DNS › Ağ ve internet"), lines)
    }

    @Test fun `the report of the night`() {
        val s = School.read(listOf("123", "soz\t4", "sinav\t255\t227\t2\t228\t2", "kendi\t4\t0\t0\t4\t0", "sonuc\tyeni", "fikir\tbu iş çok uzadı\t0.700\tfener.on\tfeneri aç\tS\t0.3\tsaat kaç", "bitti"))
        assertTrue(s.better && s.finished)
        assertEquals(listOf(255, 227, 2, 228, 2), s.exam)
        assertEquals("feneri aç", s.ideas.single().second.idea!!.words)
        assertFalse(School.read(listOf("soz\t4")).finished)
    }

    @Test fun `what was not understood is kept for the night`() {
        val folder = java.nio.file.Files.createTempDirectory("gece").toFile()
        try {
            val b = Brain(folder, { it.run() })
            b.record("bodrumda göz gözü görmüyor", AssistantEngine.NOT_UNDERSTOOD, false)
            b.record("feneri aç", "Fener açılamadı", false)
            b.record("şifremi unuttum galiba", AssistantEngine.NOT_UNDERSTOOD, false)
            b.record("saat kaç", "Saat 10", true)
            assertEquals(listOf("bodrumda göz gözü görmüyor"), b.unsolved())
            val idea = thought("0.700\tfener.on\tfeneri aç")
            assertEquals("feneri aç" to "feneri aç", Night.offer(b, "bodrumda göz gözü görmüyor", idea))
            b.wrong("bodrumda göz gözü görmüyor", "feneri aç")
            assertNull(Night.offer(b, "bodrumda göz gözü görmüyor", idea))
        } finally { folder.deleteRecursively() }
    }

    @Test fun `the weather somewhere else`() {
        fun web(s: String) = (Understanding.of(s).steps.singleOrNull() as? LocalTask.Web)?.text
        assertEquals("kayseri hava durumu", web("kayseri hava durumu"))
        assertEquals("kayseride hava durumu", web("kayseride hava nasıl"))
        assertEquals("ankarada yarın hava durumu", web("yarın ankarada hava nasıl olacak"))
        assertEquals(Understanding.of("hava nasıl").steps, Understanding.of("bugün hava nasıl").steps)
        for (s in listOf("hava çok güzel", "havalar nasıl güzelleşti", "hava yastığı nasıl çalışır")) assertNull(s, web(s))
        assertEquals("konya hava durumu", web("konya'da hava nasıl"))
        assertEquals("nilüferin hava durumu", web("nilüferin hava durumuna bak"))
        assertEquals("cumartesi hava durumu", web("cumartesi hava nasıl olacak"))
        assertEquals("salı günü izmir hava durumu", web("salı günü izmir'de hava nasıl olur"))
        assertEquals("izmirde yarın hava durumu", web("yarın izmirde yağmur yağacak mı"))
        for (s in listOf("kar yağıyor", "hava pazar günü güzeldi", "pazar nasıl geçti", "yarın pazar var mı")) assertNull(s, web(s))
    }

    @Test fun `getting up and getting an app`() {
        val evening = 23 * 60
        fun of(s: String, now: Int = evening) = Understanding.of(s, now = now).steps
        val six = listOf<LocalTask>(LocalTask.Alarm(6, 0))
        for (s in listOf("yarın sabah altıda uyanacağımı hatırla", "yarın sabah altıda uyanacağım", "yarın altıda kalkmam gerekiyor", "altıda uyanmam lazım")) assertEquals(s, six, of(s))
        assertEquals("after midnight", six, of("yarın sabah altıda uyandır", 30))
        assertEquals("at noon it is the day after", emptyList<LocalTask>(), of("yarın on beşte uyandır", 12 * 60))
        for (s in listOf("ben yarın altıda uyanmam", "tren yarın altıda kalkacak", "altıda kalkarım", "altıda kalkacağım", "sabah erken kalkacağım")) assertEquals(s, emptyList<LocalTask>(), of(s))
        for (s in listOf("uygulama indirmek istiyorum", "yeni uygulama indir", "oyun yükle")) assertEquals(s, listOf<LocalTask>(LocalTask.Open(Use.STORE)), of(s))
        for (s in listOf("bankanın uygulamasını indir", "sesi indir", "uygulama indirdim")) assertEquals(s, false, LocalTask.Open(Use.STORE) in of(s))
    }

    @Test fun `names without a verb run something that exists`() {
        for (s in listOf("alarm kur", "yeni alarm", "alarm ekle", "vpn", "veri tasarrufu", "pil bilgileri")) {
            val run = Understanding.of(s).steps.single() as LocalTask.Run
            assertEquals(s, true, run.id in Catalog.entries)
        }
    }

    @Test fun `short words the ear gets wrong next to one that settles them`() {
        assertEquals("alarm kur", Mend.of("adam kur", true))
        assertEquals("yarın yediye alarm kur", Mend.of("yarın yediye adam kur", true))
        assertEquals("selfi çek", Mend.of("telfi çek", true))
        assertEquals("ana menüye dön", Mend.of("anne menüye dön", true))
        for (s in listOf("anne yemeğe dön", "adam geldi", "alan büyük")) assertNull(s, Mend.of(s, true))
    }

    @Test fun `who is to be called`() {
        assertEquals("annemi", People.wanted("annemi ara"))
        for (s in listOf("ara", "internette kedi ara", "feneri aç", "ayarlarda pil ara")) assertNull(s, People.wanted(s))
        val people = listOf("Annem" to "1", "Ahmet Usta" to "2", "Ahmet Yılmaz" to "3", "Doktor" to "4")
        assertEquals("1", People.match("annemi", people)?.second)
        assertEquals("4", People.match("doktoru", people)?.second)
        assertNull("two of them", People.match("ahmet", people))
        assertNull(People.match("zeynep", people))
    }

    @Test fun `what stands in the calendar`() {
        for ((s, d) in listOf("yarın ne işim var" to 1, "bugün takvimde ne var" to 0, "takvimimde ne var" to 0, "yarın randevum var mı" to 1)) assertEquals(s, d, Agenda.day(s))
        for (s in listOf("takvimi aç", "bugün hava nasıl", "yarın işe gideceğim", "etkinlik ekle")) assertNull(s, Agenda.day(s))
    }

    @Test fun `a short answer that was heard badly`() {
        val c = listOf("Pil", "Koyu tema", "Gizli DNS").map { Choice(it, it, emptyList()) }
        assertEquals(c[2], Places.pick("aç", c))
        assertNull(Places.pick("aç", c.take(2)))
        assertNotNull(Use.of("Haritayı aç"))
    }
}
