package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Calendar

class DiaryTest {
    @get:Rule val folder = TemporaryFolder()
    private var now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 29, 14, 0, 0) }.timeInMillis
    private fun brain() = Brain(folder.root, Runnable::run) { now }
    private fun has(answer: String?, vararg parts: String) { for (p in parts) assertTrue("$p in: $answer", answer!!.contains(p)) }

    @Test fun `the reason is the real one, also after a restart`() {
        val b = brain()
        assertNull(b.teach("eve geldim", "wifi aç"))
        b.record("şimdi eve geldim", "Wi-Fi açıldı", true, because = Because(Why.SAME, "wifi aç", "eve geldim"))
        has(brain().answer("bunu neden yaptın"), "şimdi eve geldim", "Öğrettiğin \"eve geldim\"", "wifi aç")
        b.record("yolumu göremiyorum", "Fener açıldı", true, because = Because(Why.LESSON, "feneri aç"))
        has(brain().answer("Neden yaptın?"), "sen öğrettin", "karanlık bir yer aydınlanır")
        b.record("merdivende ışık yok", "Fener açıldı", true, because = Because(Why.YES, "feneri aç"))
        has(b.answer("niye öyle yaptın"), "onayladın")
        b.record("sesi kıs", "Ses yüzde 40", true, because = Because(Why.RULE))
        has(b.answer("neden"), "bildiğim bir komut")
        // Asked by name, it is not about the last one.
        has(b.answer("feneri neden açtın"), "merdivende ışık yok")
        has(b.answer("neden wifi açtın"), "eve geldim")
        assertEquals("Günlüğümde öyle bir iş bulamadım", b.answer("bluetoothu neden kapattın"))
    }

    @Test fun `what an old version did has no invented reason`() {
        folder.root.resolve("gunluk.jsonl").writeText("{\"an\":$now,\"soz\":\"feneri aç\",\"cevap\":\"Fener açıldı\",\"oldu\":true,\"is\":true}\n")
        has(brain().answer("neden yaptın"), "Nedenini o zaman not etmemiştim")
    }

    @Test fun `what it did not do and why`() {
        val b = brain()
        assertEquals("Günlüğümde yapamadığım öyle bir iş yok", b.answer("neden yapmadın"))
        b.record("belleği temizle", "Root izni yok.", false)
        has(b.answer("neden yapamadın"), "belleği temizle", "Root izni yok")
        has(b.answer("neden temizlemedin"), "belleği temizle"); assertEquals("Günlüğümde yapamadığım öyle bir iş yok", b.answer("neden çalmadın"))
        b.record("bodrumda göz gözü görmüyor", AssistantEngine.NOT_UNDERSTOOD, false)
        has(b.answer("neden anlamadın"), "bodrumda göz gözü görmüyor", "hiçbir işe bağlayamadım")
        b.record("galeri aç", "Tamam, yapmadım", true, work = false, because = Because(Why.DENIED))
        has(b.answer("neden yapmadın"), "sen hayır dedin")
        b.record("kendimi çekeceğim", "\"selfie çek\" mı istedin?", true, work = false, because = Because(Why.ASKED, "selfie çek"))
        has(b.answer("bunu neden sordun"), "kendimi çekeceğim", "selfie çek")
    }

    @Test fun `what it did not understand, until it is taught`() {
        val b = brain()
        assertEquals("Anlamadığım bir söz kalmadı", b.answer("neyi anlamadın"))
        b.record("bodrumda göz gözü görmüyor", AssistantEngine.NOT_UNDERSTOOD, false)
        now += 60_000
        b.record("kulağım çınladı", AssistantEngine.NOT_UNDERSTOOD, false)
        b.record("belleği temizle", "Root izni yok.", false)
        has(b.answer("neyi anlamadın"), "\"kulağım çınladı\", \"bodrumda göz gözü görmüyor\"", "\"kulağım çınladı\" derken ne istemiştin?")
        assertEquals("kulağım çınladı", b.puzzle("neleri anlamadın"))
        assertNull(b.teach("kulağım çınladı", "sesi kıs"))
        assertEquals("bodrumda göz gözü görmüyor", b.puzzle("bugün neyi anlamadın"))
        assertEquals("Dün anlamadığım bir söz kalmadı", b.answer("dün neyi anlamadın"))
        assertNull(b.puzzle("ne yaptın"))
    }

    @Test fun `yesterday and other days`() {
        val b = brain()
        repeat(4) { b.record("feneri aç", "Fener açıldı", true) }
        b.record("telfi çek", AssistantEngine.NOT_UNDERSTOOD, false)
        b.teach("yolumu göremiyorum", "feneri aç")
        now += 86_400_000L
        b.record("saat kaç", "Saat 14:00", true)
        val c = brain()
        has(c.answer("dün ne yaptın"), "Dün 4 iş yaptım, 1 sözü yapamadım", "feneri aç 4 kez")
        has(c.answer("dün neler yaptın acaba"), "Dün 4 iş")
        has(c.answer("bugün ne yaptın"), "Bugün 1 iş yaptım, 0 sözü")
        has(c.answer("bu hafta ne yaptın"), "Son yedi günde 5 iş")
        has(c.answer("dün ne öğrendin"), "Dün 1 söz öğrendim", "yolumu göremiyorum")
        assertEquals("Bugün yeni bir söz öğrenmedim", c.answer("bugün ne öğrendin"))
        assertEquals("Önceki gün için kaydım yok", c.answer("önceki gün ne yaptın"))
        assertEquals("Dün sabah için kaydım yok", c.answer("dün sabah ne yaptın"))
        has(c.answer("en son ne yaptın"), "Saat 14.00", "saat kaç")
        now += 86_400_000L
        assertEquals("Bugün henüz bir şey yapmadım", brain().answer("bugün ne yaptın"))
        has(brain().answer("en son ne yaptın"), "Dün 14.00")
    }

    @Test fun `questions about something else are left alone`() {
        for (q in listOf("ne yaptın mı", "okulda ne yaptın", "ne yapıyorsun", "neden", "dün maç ne oldu", "ne aldın", "feneri aç", "hava neden soğuk", "saat kaç", "neler yapabilirsin", "nasılsın", "ne haber"))
            if (q != "neden") assertNull(q, brain().answer(q))
        assertFalse(Diary.plain("neden geldin")); assertFalse(Diary.plain("neden")); assertTrue(Diary.plain("bunu neden yaptın"))
    }

    @Test fun `the no and the right command in one breath`() {
        for ((said, instead) in listOf("hayır feneri aç" to "feneri aç", "Hayır, sesi kıs dedim" to "sesi kıs", "yanlış anladın wifi kapat" to "wifi kapat", "yok yok kamerayı aç" to "kamerayı aç", "onu demedim galeri aç demek istedim" to "galeri aç"))
            assertEquals(said, instead, Brain.correction(said))
        for (s in listOf("hayır", "yanlış anladın", "feneri aç", "hayırlı olsun", "yanlış")) assertNull(s, Brain.correction(s))
    }

    @Test fun `which command is the answer to a no`() {
        fun yes(open: String, said: String) = Brain.explains(open, said, Understanding.of(said).steps)
        assertTrue(yes("bir uygulama kuracağım", "aurora store uygulamasını aç"))
        assertTrue(yes("kaleni geç", "pil kaç"))
        assertTrue(yes("ana sayfasına dön", "ana sayfaya dön"))
        assertFalse(yes("biraz dinlenmek istiyorum", "ana sayfaya dön"))
        assertFalse(yes("biraz dinlenmek istiyorum", "geri"))
        assertFalse(yes("biraz dinlenmek istiyorum", "telefonu yeniden başlat"))
        assertFalse(yes("biraz dinlenmek istiyorum", "zurna"))
        // Found on the phone: the opposite of a lesson was taught with the lesson itself.
        val steps = Understanding.of("parlaklığı azalt").steps
        assertFalse(Brain.explains("eve gelmedim", "eve geldim", steps)); assertTrue(Brain.explains("eve vardım", "eve geldim", steps))
    }

    @Test fun `a denied variant does not cost the lesson`() {
        val b = brain()
        b.teach("eve geldim", "wifi aç")
        assertNotNull(b.same("şimdi eve geldim"))
        b.wrong("şimdi eve geldim", "wifi aç")
        assertNull(brain().same("şimdi eve geldim"))
        assertNotNull(brain().recall("eve geldim"))
        assertTrue(b.against("eve gelmedim", "wifi aç")); assertFalse(b.against("eve vardım", "wifi aç"))
    }

    @Test fun `the results are the ones the language model learns with`() {
        fun lines(f: File) = f.readLines()
        assertEquals(lines(File("../../../mantik/sonuclar.txt")), lines(File("src/main/resources/anlama/sonuclar.txt")))
        assertEquals("karanlık bir yer aydınlanır, kişi önünü görür", Diary.result("ışığı yak"))
    }
}
