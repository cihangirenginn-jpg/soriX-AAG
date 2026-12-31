package com.nxg.openclawproot.assistant

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BrainTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = 1_767_000_000_000L
    private fun brain() = Brain(folder.root, Runnable::run) { now }
    private val lessons by lazy { folder.root.resolve("dersler.jsonl") }

    @Test fun aLessonSurvivesARestart() {
        assertNull(brain().teach("yolumu göremiyorum", "feneri aç"))
        assertEquals("feneri aç", brain().recall("Yolumu GÖREMİYORUM")?.means)
        assertEquals(Understanding.of("feneri aç").steps, Brain.steps("feneri aç"))
    }

    @Test fun aBrokenLineCostsOnlyItself() {
        brain().teach("yolumu göremiyorum", "feneri aç")
        lessons.appendText("{\"ne\":\"ogr")
        brain().teach("kulağım çınladı", "sesi kıs")
        assertEquals(listOf("feneri aç", "sesi kıs"), brain().all().map { it.means })
    }

    @Test fun refusesDangerousAndUselessLessons() {
        val b = brain()
        for ((said, means) in listOf(
            "bittim ben" to "telefonu yeniden başlat", "evet" to "feneri aç", "feneri aç" to "sesi kıs", "feneri açma" to "feneri aç",
            "yolumu göremiyorum" to "zurna bamya", "şifrem kedi oldu" to "feneri aç", "bunu hallet" to "internette kedi ara"
        )) assertNotNull("$said -> $means", b.teach(said, means))
        assertTrue(b.all().isEmpty())
    }

    @Test fun aDeniedLessonIsGoneAndNotOfferedAgain() {
        val b = brain()
        b.teach("kaderi genç", "galeri aç")
        b.wrong("kaderi genç", "galeri aç")
        for (x in listOf(b, brain())) { assertNull(x.recall("kaderi genç")); assertTrue(x.isRefused("kaderi genç", "galeri aç")) }
        assertNull(b.teach("kaderi genç", "galeri aç"))
        assertFalse(brain().isRefused("kaderi genç", "galeri aç"))
    }

    @Test fun aKnownSentenceIsDoubtedButKeepsItsMeaning() {
        val b = brain()
        b.wrong("feneri aç", null); assertFalse(b.doubtful("feneri aç"))
        b.wrong("feneri aç", null); assertTrue(brain().doubtful("feneri aç"))
        b.right("feneri aç"); assertFalse(brain().doubtful("feneri aç"))
    }

    @Test fun asksAboutAlmostTheSameSentence() {
        val b = brain()
        b.teach("yolumu göremiyorum", "feneri aç")
        assertEquals("feneri aç", b.near("yolumu görmüyorum")?.means)
        assertNull(b.near("yemeği beğenmiyorum"))
        b.wrong("yolumu görmüyorum", "feneri aç")
        assertNull(b.near("yolumu görmüyorum"))
    }

    @Test fun understandsTeachingAndDenying() {
        assertEquals("yolumu göremiyorum" to "feneri aç", Brain.lesson("yolumu göremiyorum deyince feneri aç"))
        assertEquals("ben yatıyorum" to "sesi kapat", Brain.lesson("ben yatıyorum dediğimde sesi kapat"))
        assertNull(Brain.lesson("feneri aç"))
        assertTrue(Brain.denies("Yanlış anladın")); assertFalse(Brain.denies("yanlış numara"))
    }

    @Test fun theDiaryAnswersAndHidesSecrets() {
        val b = brain()
        assertEquals("Henüz bir şey yapmadım", b.answer("en son ne yaptın"))
        b.record("feneri aç", "Fener açıldı", true)
        b.record("şifrem 1234 yaz", "Yazıldı", true)
        b.record("kaderi genç", "\"galeri aç\" mı dedin?", true, work = false)
        b.record("zurna", "Bunu yapamıyorum", false)
        assertFalse(folder.root.resolve("gunluk.jsonl").readText().contains("1234"))
        assertTrue(brain().answer("bugün ne yaptın")!!.startsWith("Bugün 2 iş yaptım, 1 sözü yapamadım"))
        now += 2 * 86_400_000L
        assertEquals("Bugün henüz bir şey yapmadım", brain().answer("bugün ne yaptın"))
        assertNull(b.answer("feneri aç"))
    }

    @Test fun staysFastWhenFull() {
        val b = brain()
        val roots = listOf("kapı", "masa", "bulut", "deniz", "kalem", "yorgan", "perde", "tencere", "gömlek", "merdiven")
        for (i in 0 until Brain.MAX_LESSONS) b.teach("${roots[i % 10]} ${roots[i / 10 % 10]} ${"abcde"[i / 100]}zurna gibi", "feneri aç")
        assertEquals(Brain.MAX_LESSONS, b.all().size)
        assertNotNull(b.teach("bir tane daha olsun", "feneri aç"))
        repeat(200) { b.recall("masa kapı"); b.near("bambaşka bir cümle söyledim") }
        val t0 = System.nanoTime(); repeat(1000) { b.recall("masa kapı") }; val t1 = System.nanoTime(); repeat(100) { b.near("bambaşka bir cümle söyledim") }; val t2 = System.nanoTime()
        println("OZET beyin: bilinen soz ${(t1 - t0) / 1000_000} us, benzer arama ${(t2 - t1) / 100_000} us")
        assertTrue((t2 - t1) / 100 < 50_000_000)
        val s = System.nanoTime(); assertEquals(Brain.MAX_LESSONS, brain().all().size); println("OZET beyin: acilis ${(System.nanoTime() - s) / 1000_000} ms")
    }

    @Test fun oldHistoryIsTidiedUp() {
        val b = brain()
        repeat(150) { b.teach("yolumu göremiyorum", "feneri aç"); b.forget("yolumu göremiyorum") }
        b.teach("yolumu göremiyorum", "feneri aç")
        brain()
        assertEquals(1, lessons.readLines().size)
        assertEquals("feneri aç", brain().recall("yolumu göremiyorum")?.means)
    }

    /** Turning the diary off also deletes it. Lessons stay. */
    @Test fun aDiaryThatIsNotWantedIsGone() {
        val b = brain()
        b.teach("yolumu göremiyorum", "feneri aç")
        b.record("kömürlük çok kasvetli oldu", "Anlayamadım", false)
        assertEquals(1, b.unsolved().size)
        b.clearDiary()
        assertEquals(0, b.unsolved().size)
        assertEquals(0, brain().unsolved().size)
        assertEquals(1, brain().all().size)
    }
}
