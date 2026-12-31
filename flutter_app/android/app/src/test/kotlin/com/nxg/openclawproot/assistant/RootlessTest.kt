package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootlessTest {
    @Test fun settingsAreReadAndWritten() {
        assertEquals(
            listOf(Plain.Put("system", "screen_brightness_mode", "0"), Plain.Put("system", "screen_brightness", "90")),
            Plain.of("settings put system screen_brightness_mode 0 && settings put system screen_brightness 90")
        )
        assertEquals(listOf(Plain.Put("system", "font_scale", "0.85")), Plain.of("settings put system font_scale 0.85"))
        assertEquals(listOf(Plain.Get("global", "zen_mode")), Plain.of("settings get global zen_mode"))
    }

    @Test fun pagesAndAppsAreOpened() {
        assertEquals(listOf(Plain.Open("android.settings.SOUND_SETTINGS", flags = 0x10008000)), Plain.of("am start -f 0x10008000 -a android.settings.SOUND_SETTINGS"))
        assertEquals(listOf(Plain.Open(component = "com.whatsapp/.Main")), Plain.of("am start -n 'com.whatsapp/.Main'"))
        assertEquals(
            listOf(Plain.Open("a.CAMERA", extras = mapOf("facing" to 1, "front" to true))),
            Plain.of("am start -a a.CAMERA --ei facing 1 --ez front true")
        )
    }

    /** Half of a command must never run: what is not fully understood stays with the shell. */
    @Test fun theRecorderNeedsNoShell() {
        assertEquals(listOf(Plain.Open(component = "org.lineageos.recorder/.RecorderActivity")), Plain.of(Catalog.entries.getValue("kaydedici").run))
    }

    @Test fun everythingElseIsLeftToRoot() {
        listOf("svc power reboot", "svc power shutdown", "am kill-all", "am start", "am start -a", "am start -a x --es k v", "am start -f zz -a x",
            "settings put system font_scale 1.0; reboot", "settings put secure x '1'", "settings get global x | sed s/null/1/",
            "settings put system a 1 && svc power reboot", "input keyevent 187; sleep 0.6; input keyevent 187", "").forEach { assertNull(it, Plain.of(it)) }
    }

    @Test fun mostOfTheCatalogNeedsNoShell() {
        val pages = Catalog.entries.values.filter { it.kind == 'P' }
        pages.forEach { assertNotNull(it.id, Plain.of("am start -f 0x10008000 -a ${it.run}")) }
        listOf("oynat", "duraklat", "sonraki", "onceki", "bildirimpaneli", "hizliayar", "panelkapat", "selfie", "yenimesaj", "yenikisi", "sure60", "yazibuyuk")
            .forEach { assertNotNull(it, Plain.of(Catalog.entries[it]!!.run)) }
        listOf("dondurme.on", "rahatsiz.on", "rahatsiz.off", "geceisigi.on", "siyahbeyaz.on")
            .forEach { assertNotNull(it, Plain.of(Catalog.entries[it]!!.run)) }
    }

    @Test fun switchStatesOfAndroid() {
        listOf("1", "2").forEach { assertTrue(it, QuickSwitch.on(it)) }
        listOf("0", "3", null).forEach { assertFalse("$it", QuickSwitch.on(it)) }
    }

    @Test fun ringerThatWasSilentGetsItsOldVolumeBack() {
        assertEquals(70, Loud.target(70, "+", woken = true))
        assertEquals(20, Loud.target(0, "+", woken = true))
        assertEquals(100, Loud.target(70, "100", woken = true))
        assertEquals(90, Loud.target(70, "+", woken = false))
        assertEquals(100, Loud.target(95, "+", woken = false))
        assertEquals(0, Loud.target(10, "-", woken = false))
        listOf("+", "50", "100").forEach { assertTrue(it, Loud.raises(it)) }
        listOf("-", "0").forEach { assertFalse(it, Loud.raises(it)) }
    }
}
