package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllablesTest {
    @Test fun splitsLikeTurkish() {
        for (s in listOf("fe ne ri", "ka ran lık", "par lak lı ğı nı", "sa at", "spor", "türk çe", "aç", "e lekt rik"))
            assertEquals(s, Syllables.split(s.replace(" ", "")).joinToString(" "))
        assertEquals("fe·ne·ri  aç", Syllables.shown("feneri [unk] aç"))
        assertEquals("", Syllables.shown("[unk]"))
    }

    @Test fun nearSoundsCountMoreThanFarOnes() {
        assertEquals(1.0, Syllables.alike("Feneri aç", "feneri aç"), 1e-9)
        assertTrue(Syllables.alike("kap", "gab") > Syllables.alike("kap", "sel"))
        assertTrue(Syllables.alike("parlaklığını", "parlaklını") > 0.9)
    }

    private fun heard(catalog: String, free: String, syllables: String) =
        SecondPass.bySound(SecondPass.Heard("asistan $free", "", false, "asistan $catalog", syllables = syllables))

    @Test fun severalUnclearHearingsMakeOneCommand() {
        val (match, sure) = heard("karanlık temayı aç", "karanlık duyamıyor", "ran lık te mi")!!
        assertEquals("karanlık temayı aç", match.text)
        assertTrue(sure)
        // Only one ear heard it: that is a question at most.
        assertFalse(heard("pil tasarrufu açık mı", "islam kutsal bir çocuk", "pil ta")?.second ?: false)
    }

    @Test fun noNeverBecomesYes() {
        assertNull(heard("konumu kapat", "konumu kapatma", "ko nu mu ka pat ma"))
        assertFalse(heard("konumu kapat", "konumu kapat", "ko nu mu ka pat ma")?.second ?: false)
    }

    @Test fun talkInTheRoomIsNoCommand() {
        assertNull(heard("bana bir videoyu oynat", "bana bir hikaye anlat", "ba na bil git ay and at"))
        assertNull(heard("akşam git", "dün akşam sinemaya gitti", "ak şam git"))
        assertNull(heard("", "", ""))
        assertFalse(heard("alarmı duymuyorum", "alarmı duymadım bu sabah", "lar mı")?.second ?: false)
    }

    @Test fun everySyllableOfOurSentencesCanBeListenedFor() {
        assertTrue(Syllables.grammar.size > Catalog.spoken.size / 2)
        assertTrue(Syllables.grammar.none { it.isBlank() })
    }

    @Test fun oneTypedWordIsEnoughForTheBattery() {
        for (s in listOf("Pil", "şarj")) assertTrue(s, Understanding.of(Understanding.typed(s)).steps.isNotEmpty())
        assertEquals("pile dokun", Understanding.typed("pile dokun"))
    }
}
