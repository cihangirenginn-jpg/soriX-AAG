package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenTest {
    @Test fun readsOnlyTheTitleOfARow() =
        assertEquals("Ayarlar açıldı, Sistem seçildi.", Spoken.of("Ayarlar açıldı, \"Sistem, Diller, hareketler\" seçildi"))

    @Test fun readsTimes() {
        assertEquals("Saat yedi otuz.", Spoken.of("Saat 07:30"))
        assertEquals("Saat dokuz sıfır beş.", Spoken.of("Saat 09:05"))
        assertEquals("Alarm yirmi için kuruldu.", Spoken.of("Alarm 20:00 için kuruldu"))
    }

    @Test fun percent() = assertEquals("Pil yüzde doksan iki.", Spoken.of("Pil %92"))

    @Test fun foreignNames() = assertEquals("vay fay kapatıldı.", Spoken.of("Wi-Fi kapatıldı"))

    @Test fun staysShort() {
        assertTrue(Spoken.of("kelime ".repeat(100)).length <= 221)
        assertEquals("", Spoken.of(" "))
    }
}
