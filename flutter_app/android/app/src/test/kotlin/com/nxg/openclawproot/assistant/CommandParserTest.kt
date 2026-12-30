package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {
    private fun one(text: String) = CommandParser.parse(text).single()

    @Test fun togglesDevices() {
        assertEquals(Command(Action.TORCH, on = true), one("Feneri aç"))
        assertEquals(Command(Action.TORCH), one("feneri kapat"))
        assertEquals(Command(Action.WIFI), one("Wi-Fi'ı kapat"))
        assertEquals(Command(Action.WIFI, on = true), one("KABLOSUZ AĞI AÇ"))
        assertEquals(Command(Action.BLUETOOTH, on = true), one("Bluetooth'u aç"))
        assertEquals(Command(Action.MOBILE_DATA), one("mobil veriyi kapat"))
        assertEquals(Command(Action.AIRPLANE, on = true), one("uçak modunu aç"))
    }

    @Test fun volumeAndBrightness() {
        assertEquals(Action.VOLUME_UP, one("sesi aç").action)
        assertEquals(Action.VOLUME_DOWN, one("sesi kıs").action)
        assertEquals(Action.MUTE, one("sesi kapat").action)
        assertEquals(Command(Action.VOLUME_SET, percent = 35), one("sesi yüzde otuz beş yap"))
        assertEquals(Command(Action.VOLUME_SET, percent = 40), one("sesi %40 yap"))
        assertEquals(Command(Action.BRIGHTNESS_SET, percent = 100), one("parlaklığı yüzde yüz yap"))
        assertEquals(Action.BRIGHTNESS_DOWN, one("parlaklığı azalt").action)
    }

    @Test fun similarSentencesStayApart() {
        assertEquals(Action.TIME, one("saat kaç").action)
        assertEquals("com.android.deskclock", one("saati aç").app)
        assertEquals(Action.LOCK, one("ekranı kapat").action)
        assertEquals(Action.SCREENSHOT, one("ekran görüntüsü al").action)
        assertEquals(Action.HOME, one("ana ekrana dön").action)
        assertEquals(Action.BATTERY, one("pil yüzde kaç").action)
    }

    @Test fun onlyPowerActionsNeedConfirmation() {
        assertTrue(one("telefonu yeniden başlat").needsConfirmation)
        assertTrue(one("telefonu kapat").needsConfirmation)
        assertFalse(one("feneri kapat").needsConfirmation)
    }

    @Test fun runsSeveralCommandsOrNone() {
        assertEquals(listOf(Action.TORCH, Action.VOLUME_DOWN), CommandParser.parse("feneri aç ve sesi kıs").map { it.action })
        assertTrue(CommandParser.parse("feneri aç ve pizza söyle").isEmpty())
    }

    @Test fun refusesUnclearOrNegatedRequests() {
        for (t in listOf("", "telefonu kapatma", "feneri açma", "wifi", "feneri aç kapat", "bugün hava nasıl", "sesi yüzde beş yüz artırma",
            // Room chatter as the small model actually misheard it on a Mi 9 Lite.
            "yüz aç yeniden yüzde kaç", "dön git pil uçak modunu"))
            assertTrue(t, CommandParser.parse(t).none { it.needsConfirmation || it.action == Action.TORCH || it.action == Action.WIFI })
        assertTrue(CommandParser.parse("bugün hava nasıl").isEmpty())
    }

    @Test fun wakeWord() {
        assertEquals("feneri ac", CommandParser.afterWakeWord("Asistan, feneri aç"))
        assertEquals("", CommandParser.afterWakeWord("asistan"))
        assertNull(CommandParser.afterWakeWord("feneri aç"))
    }

    @Test fun everyGrammarPhraseIsUnderstood() {
        val connectors = setOf(CommandParser.WAKE_WORD, "ve", "iptal")
        for (p in (CommandParser.grammar - listOf("dokun", "yaz", "ara")) - connectors) assertEquals(p, 1, CommandParser.parse(p).size)
    }
}
