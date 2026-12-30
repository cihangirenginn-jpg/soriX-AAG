package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowUpTest {
    @Test fun closesOnItsOwn() {
        val f = FollowUp()
        assertFalse(f.isOpen(1))
        f.open(1000)
        assertTrue(f.isOpen(15_900)); assertFalse(f.isOpen(16_000))
        f.speaking(20_000); f.hearing(20_000)
        assertFalse("nothing reopens it", f.isOpen(20_001))
    }

    @Test fun startsAfterOurOwnVoice() {
        val f = FollowUp()
        f.open(0); f.speaking(4000)
        assertTrue(f.isOpen(18_900)); assertFalse(f.isOpen(19_000))
    }

    @Test fun lateSentenceMayFinish() {
        val f = FollowUp()
        f.open(0); f.hearing(14_500)
        assertTrue(f.isOpen(17_400)); assertFalse(f.isOpen(17_500))
    }

    @Test fun televisionCannotHoldItOpen() {
        val f = FollowUp()
        f.open(0)
        for (t in 0L..60_000L step 200) f.hearing(t)
        assertFalse(f.isOpen(23_000))
    }

    @Test fun roomTalkIsNotSentOut() {
        assertTrue(FollowUp.allows(Understanding.of("sesi kıs").steps))
        assertTrue(FollowUp.allows(Understanding.of("yarın hava nasıl olacak").steps))
        assertFalse(FollowUp.allows(listOf(LocalTask.Web("komşunun adı"))))
        assertFalse(FollowUp.allows(Understanding.of("telefonu kapat").steps))
        assertFalse(FollowUp.allows(emptyList()))
        assertTrue(FollowUp.ends("Tamam")); assertFalse(FollowUp.ends("tamam feneri aç"))
    }

    /** Sentences people say to each other, with none of them meant for the phone. */
    @Test fun leavesTalkInTheRoomAlone() {
        val talk = """bugün markete gittin mi;akşam yemekte ne var;bana su getir;kapıyı kapat;pencereyi aç;televizyonun sesi güzelmiş
            nasılsın;günaydın;çocuklar okuldan geldi mi;yarın işe gidecek misin;çayı koy;ışıklar yine gitmiş;telefonum nerede
            annemi ara dedim ama aramadı;saat beşte buluşalım;ekmek aldın mı;bu film çok uzun sürdü;hadi çıkalım;gel buraya
            onu bana ver;sen ne diyorsun;kitabı masaya koy;arabayı yıkattım;dün gece hiç uyumadım;şarkıyı çok sevdim;buzdolabını kapat
            aferin oğlum;kapıya bak;yemeği ocaktan al;geri gelecek misin;bir dakika bekle;kaç para verdin;telefonu bana uzat"""
            .lines().flatMap { it.split(";") }.map { it.trim() }.filter { it.isNotEmpty() }
        val acted = talk.map { it to Understanding.of(it).steps }.filter { FollowUp.allows(it.second) && !FollowUp.failsSilently(it.second) }
        println("ODA ${talk.size} cumle, calisan: $acted")
        assertEquals(emptyList<Any>(), acted)
    }

    @Test fun nameAloneOpensTheApp() {
        assertEquals("org.lineageos.jelly", (Understanding.appNamed("tarayıcı") as LocalTask.Device).command.app)
        assertNull(Understanding.appNamed("efendim"))
        assertNull(Understanding.appNamed("saat"))
        assertNull(Understanding.appNamed("kamera bozuldu"))
    }

    @Test fun asksInsteadOfGivingUp() {
        fun guess(free: String, catalog: String, screen: String) =
            SecondPass.guess(SecondPass.Heard("asistan $free", "asistan $screen", screen != "", "asistan $catalog", catalog != ""), false)
        assertEquals("galeri aç", guess("kaderi genç", "", "galeri aç")?.first)
        assertEquals("alarm sesini kıs", guess("haller misiniz", "alarm sesini kıs", "")?.first)
        assertNull("no means no", guess("konumu kapatma", "konumu kapat", "konumu kapat"))
        assertNull("nothing alike", guess("dün akşam sinemaya gittik", "zar at", "geri dön"))
    }
}
