package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalParserTest {
    private fun one(text: String, numbered: Boolean = false) = LocalParser.parse(text, numbered).single()
    private fun none(text: String) = assertTrue(text, LocalParser.parse(text).isEmpty())

    @Test fun touches() {
        assertEquals(LocalTask.Tap("pil", null), one("pil dokun"))
        assertEquals(LocalTask.Tap("sisteme", null), one("Sisteme dokun"))
        assertEquals(LocalTask.Tap("bese", 5), one("beşe dokun"))
        assertEquals(LocalTask.Tap("yirmi uce", 23), one("yirmi üçe dokun"))
        assertEquals(LocalTask.Tap("on iki", 12), one("on iki numaraya bas"))
        assertEquals(LocalTask.Tap("kaydet", null), one("kaydet düğmesine bas"))
        none("dokun")
    }

    @Test fun aBareNumberCountsOnlyWhileNumbersAreShown() {
        assertEquals(LocalTask.Tap("yedi", 7), one("yedi", true))
        none("yedi")
        assertTrue(LocalParser.parse("yedi elma", true).isEmpty())
    }

    @Test fun writesWithItsOwnSpelling() {
        assertEquals(LocalTask.Type("Bugün geç geleceğim"), one("Bugün geç geleceğim yaz"))
        assertEquals(LocalTask.Type("ekmek ve süt"), one("ekmek ve süt yaz"))
        assertEquals(LocalTask.Type("feneri aç ve sesi kapat"), one("yaz feneri aç ve sesi kapat"))
        none("yaz")
    }

    @Test fun searches() {
        assertEquals(LocalTask.Search("pil"), one("pil ara"))
        assertEquals(LocalTask.Web("yarın hava nasıl"), one("internette yarın hava nasıl ara"))
        assertEquals(LocalTask.Web("ankara hava durumları"), one("interneti ankara hava durumları"))
        assertEquals(LocalTask.Search("pil"), one("ara pil"))
        assertEquals(LocalTask.Tap("ag ve internete", null), one("ağ ve internete dokun"))
    }

    @Test fun movesAndNumbers() {
        assertEquals(LocalTask.Scroll("asagi"), one("aşağı in"))
        assertEquals(LocalTask.Scroll("yukari"), one("yukarı çık"))
        assertEquals(LocalTask.Scroll("saga"), one("sağa kaydır"))
        assertEquals(LocalTask.Numbers(true), one("numaraları göster"))
        assertEquals(LocalTask.Numbers(false), one("numaraları kapat"))
        assertEquals(LocalTask.Recents, one("son uygulamalar"))
        none("aşağıdaki komşu geldi")
        none("sayıları")
        none("ve aç")
    }

    @Test fun alarmsAndTimers() {
        assertEquals(LocalTask.Alarm(7, 30), one("sabah yedi buçukta alarm kur"))
        assertEquals(LocalTask.Alarm(7, 45), one("yedi kırk beşe alarm kur"))
        assertEquals(LocalTask.Alarm(20, 0), one("akşam sekizde alarm kur"))
        assertEquals(LocalTask.Alarm(0, 0), one("gece on ikide alarm kur"))
        assertEquals(LocalTask.Alarm(6, 5), one("6:05 alarm kur"))
        assertEquals(LocalTask.Timer(300), one("beş dakika sayaç kur"))
        assertEquals(LocalTask.Timer(600), one("on dakika sonra alarm kur"))
        assertEquals(LocalTask.Timer(5400), one("bir buçuk saat sayaç kur"))
        none("alarm kur")
        none("yediye çeyrek kala alarm kur")
        none("yarın yedide alarm kur")
        none("yedi alarmını kapat")
    }

    @Test fun severalSteps() {
        assertEquals(
            listOf(LocalTask.Device(Command(Action.OPEN_APP, app = "com.android.settings")), LocalTask.Tap("pile", null)),
            LocalParser.parse("ayarları aç ve pile dokun")
        )
        assertEquals(LocalTask.OpenApp("kaydediciyi"), one("kaydediciyi aç"))
        none("ayarları aç ve bana kahve yap")
    }

    @Test fun ordinaryTalkIsNothing() {
        for (s in listOf("yarın hava nasıl olacak", "bana bir fıkra anlat", "bugün çok yoruldum", "")) none(s)
        assertTrue(LocalParser.mentionsScreen("pil dokun"))
        assertTrue(!LocalParser.mentionsScreen("pil kaç"))
    }

    @Test fun findsLabels() {
        val labels = listOf("Ağ ve internet, Mobil, Wi-Fi", "Pil, %82", "Pil tasarrufu", "Sistem", "Kitaplık", "5", "15")
        fun hit(s: String) = LocalParser.match(s, labels)
        assertEquals(listOf(1), hit("pile"))
        assertEquals(listOf(2), hit("pil tasarrufuna"))
        assertEquals(listOf(3), hit("sisteme"))
        assertEquals(listOf(4), hit("kitapliga"))
        assertEquals(listOf(0), hit("internete"))
        assertEquals(listOf(0), hit("al internete"))
        assertEquals(emptyList<Int>(), hit("iki elma"))
        assertEquals(listOf(5), hit("bese"))
        assertEquals(emptyList<Int>(), hit("depolama"))
        assertEquals(emptyList<Int>(), hit("pilav"))
        assertEquals(2, LocalParser.match("ekle", listOf("Ekle", "Ekle", "Sil")).size)
        assertEquals(emptyList<Int>(), LocalParser.match("gonder", listOf("", "Geri")))
    }

    @Test fun wordsOfTheScreenGetEndings() {
        val forms = LocalParser.spokenForms(listOf("Kitaplık", "Pil, %82", "İptal"))
        assertTrue(forms.containsAll(listOf("kitaplığa", "pile", "iptal")))
    }

    @Test fun choosesBetweenTheTwoHearings() {
        fun steps(free: String, screen: String, sure: Boolean = true) =
            SecondPass.understand(SecondPass.Heard(free, screen, sure), false).steps
        assertEquals(listOf(LocalTask.Tap("pile", null)), steps("asistan bile dokun", "asistan pile dokun"))
        assertEquals(listOf(LocalTask.Type("yarın geliyorum")), steps("asistan yarın geliyorum yaz", "asistan on dokun"))
        assertEquals(listOf(LocalTask.Search("pil")), steps("asistan sayıları", "asistan pil ara"))
        assertEquals(2, steps("asistan ayarları aç ve sisteme dokun", "asistan aç ve sisteme dokun").size)
        assertEquals(listOf(LocalTask.Tap("bile", null)), steps("asistan bile dokun", "asistan [unk] dokun", false))
    }
}
