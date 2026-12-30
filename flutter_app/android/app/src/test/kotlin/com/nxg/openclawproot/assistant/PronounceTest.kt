package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PronounceTest {
    @Test fun words() {
        assertEquals("bˈɪɾ", Pronounce.word("bir"))
        assertEquals("sɪstˈæm", Pronounce.word("sistem"))
        assertEquals("icˈɪ", Pronounce.word("iki"))
        assertEquals("aɫtˈɯ", Pronounce.word("altı"))
        assertEquals("jedˈɪ", Pronounce.word("yedi"))
    }

    @Test fun softGLengthensOrGlides() {
        assertEquals("ˈaːtʃ", Pronounce.word("ağaç"))
        assertEquals("dˈaː", Pronounce.word("dağ"))
        assertEquals("dejˈɪl", Pronounce.word("değil"))
    }

    @Test fun doubleLettersAndOngoingVerbs() {
        assertEquals("ælːˈɪ", Pronounce.word("elli"))
        assertEquals("ɟelˈijɔɾ", Pronounce.word("geliyor"))
    }

    @Test fun sentencesKeepTheirPauses() = assertEquals("fenˈæɾ atʃɯɫdˈɯ, tamˈam.", Pronounce.of("Fener açıldı, tamam."))

    @Test fun unknownSignsAreSkipped() {
        assertEquals("tamˈam", Pronounce.of("🙂 tamam"))
        assertEquals("", Pronounce.of("12 %"))
    }

    @Test fun everySymbolIsKnownToTheVoice() {
        val known = "_^$ !'(),-.:;?abcdefhijklmnopqrstuvwxyzæçðøħŋœǀǁǂǃɐɑɒɓɔɕɖɗɘəɚɛɜɞɟɠɡɢɣɤɥɦɧɨɪɫɬɭɮɯɰɱɲɳɴɵɶɸɹɺɻɽɾʀʁʂʃʄʈʉʊʋʌʍʎʏʐʑʒʔʕˈˌː"
        val text = Pronounce.of("pijamalı hasta yağız şoföre çabucak güvendi. öküz ağacın gölgesinde, jilet gibi! x w q â î û?")
        assertTrue(text.filter { it !in known }, text.all { it in known })
    }

    @Test fun numbers() {
        assertEquals("sıfır", Pronounce.number(0))
        assertEquals("doksan iki", Pronounce.number(92))
        assertEquals("yüz bir", Pronounce.number(101))
        assertEquals("iki bin yirmi altı", Pronounce.number(2026))
        assertEquals("bin", Pronounce.number(1000))
    }
}
