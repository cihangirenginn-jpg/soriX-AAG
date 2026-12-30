package com.nxg.openclawproot.assistant

import org.junit.Assert.*
import org.junit.Test

class ScreenContextTest {
    private val settings = ScreenContext.View(ScreenContext.SETTINGS, listOf(
        "Ağ ve internet, Mobil, Kablosuz, hotspot", "Bağlı cihazlar, Bluetooth, eşleme", "Uygulamalar, Son uygulamalar", "Bildirimler, Bildirim geçmişi",
        "Pil, %100", "Depolama, %12 kullanıldı", "Ses ve titreşim, Ses düzeyi", "Ekran, Koyu tema", "Duvar kağıdı ve stil, Renkler", "Güvenlik ve gizlilik, Ekran kilidi",
        "Konum, Açık", "Parolalar ve hesaplar", "Sistem, Diller", "Telefon hakkında, Mi 9 Lite"))
    private fun find(free: String, closed: String = "") = ScreenContext.find(free, closed, settings)

    @Test fun aBareTitleIsEnough() {
        for ((said, title) in listOf(
            "güvenlik ve gizlilik" to "Güvenlik ve gizlilik", "güvenlik ve gizliliğe gir" to "Güvenlik ve gizlilik", "ayarlardan güvenlik ve gizlilik gir" to "Güvenlik ve gizlilik",
            "gizlilik" to "Güvenlik ve gizlilik", "bağlı cihazların" to "Bağlı cihazlar", "bağlı cihazlara gir" to "Bağlı cihazlar", "pile gir" to "Pil", "pil" to "Pil", "konum" to "Konum",
            "ekran" to "Ekran", "ekranı aç" to "Ekran", "telefon hakkında" to "Telefon hakkında", "duvar kağıdı" to "Duvar kağıdı ve stil", "ses ve titreşime bas" to "Ses ve titreşim",
            "sistem kısmına gir" to "Sistem", "uygulamalar" to "Uygulamalar", "depolamaya git" to "Depolama"
        )) find(said).let { assertEquals(said, title, it?.title); assertTrue(said, it!!.sure) }
    }

    @Test fun aSecondHearingHelpsAnUnclearOne() {
        assertEquals("Güvenlik ve gizlilik", find("güvenli gizli", "güvenlik ve gizlilik")?.title)
        assertEquals("Depolama", find("dolama", "depolama")?.title)
        assertNull(find("yemek çoktan hazır oldu gel", "depolama"))
        fun three(free: String, screen: String, catalog: String) = ScreenContext.find(free, screen, settings, catalog)
        assertTrue(three("diye bulunma", "depolama", "depolama")!!.sure)
        assertFalse(three("diye bulunma", "depolama", "")!!.sure)
        assertTrue(three("pakistan sistem", "", "")!!.sure)
        assertNull(three("konuyu kapatıldı", "konumu kapat", "konumu kapatma"))
    }

    @Test fun aSingleWordNeedsASecondWitness() {
        fun four(free: String, screen: String, narrow: String) = ScreenContext.find(free, screen, settings, "", narrow, narrow)
        assertTrue(four("", "pil", "pil")!!.sure)
        assertFalse(four("ekrem", "", "ekran")!!.sure)
        assertFalse(four("konuş", "", "konum")!!.sure)
        assertFalse(four("sistem", "", "")!!.sure)
        assertTrue(four("sistem", "sistem", "sistem")!!.sure)
        assertTrue(four("telefon hakkında", "", "")!!.sure)
        assertFalse(four("", "", "konuma gir")!!.sure)
        assertEquals("Konum", four("", "", "konuma gir")!!.title)
        for (n in listOf("gir", "duvarı", "pil bağlı", "")) assertNull(n, four("", "", n))
        assertNull(four("bugün hava çok güzel olacak", "", "pil"))
        assertTrue("asistan pil" in ScreenContext.narrow(settings.titles) && "asistan güvenlik ve gizlilik" in ScreenContext.narrow(settings.titles))
    }

    @Test fun otherTalkTapsNothing() {
        for (s in listOf("bugün hava çok güzel", "yarın görüşürüz", "gizliliğe girme", "bir", "ne", "annem aradı", "kapat", "")) assertFalse(s, find(s)?.sure == true)
    }

    @Test fun aGreetingIsNotATitle() =
        assertFalse(ScreenContext.find("iyi geceler", "", ScreenContext.View("x", listOf("Gece ışığı", "Koyu tema")))?.sure == true)

    @Test fun equalTitlesAreNotGuessed() {
        assertNull(ScreenContext.find("ayşe", "", ScreenContext.View("x", listOf("Ayşe Kaya", "Ayşe Demir"))))
    }

    @Test fun aPageThatIsNotOnTheScreen() {
        for (s in listOf("geliştirici seçenekleri", "yazı tipi", "bildirim", "tarih ve saat")) println("OZET sayfa $s -> ${ScreenContext.page(s)}")
        assertTrue(ScreenContext.pages(ScreenContext.page("bluetooth")))
        for (s in listOf("annem geldi", "yemek hazır", "ne dedin", "bizim oğlan", "tamam canım")) assertEquals(s, emptyList<LocalTask>(), ScreenContext.page(s))
    }

    @Test fun theModelDoesNotKnowKaydir() {
        // It hears "kaldır" or "kaydı" instead.
        for (s in listOf("yukarı kaldır", "yukarı kaydı", "yukarı kaydır")) assertEquals(s, listOf(LocalTask.Scroll("yukari")), Understanding.of(s).steps)
        assertEquals(listOf(LocalTask.Scroll("asagi")), Understanding.of("aşağı kaldır").steps)
    }

    @Test fun wholeTitlesForTheRecogniser() =
        assertEquals(listOf("ağ ve internet", "bağlı cihazlar"), ScreenContext.phrases(settings.titles).take(2))
}
