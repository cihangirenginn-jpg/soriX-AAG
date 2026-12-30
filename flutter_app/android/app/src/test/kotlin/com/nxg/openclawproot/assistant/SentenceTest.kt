package com.nxg.openclawproot.assistant

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceTest {
    private val second = VoiceService.RATE * 2
    private fun sound(value: Int, bytes: Int = second) = ByteArray(bytes) { value.toByte() }

    @Test fun startsAtTheWakeWord() {
        val s = Sentence()
        s.add(sound(1)); s.clear() // An earlier sentence still counts for the recogniser's clock.
        s.add(sound(2)); s.add(sound(3))
        assertArrayEquals(sound(3), s.from(2.0))
        assertEquals(second * 2, s.from(0.0).size)
        assertEquals(0, s.from(99.0).size)
    }

    @Test fun keepsTheNewestSoundAfterLongTalk() {
        val s = Sentence(maxBytes = second * 3)
        for (i in 1..10) s.add(sound(i))
        assertArrayEquals(sound(9) + sound(10), s.from(8.0))
        assertEquals(second * 3, s.from(0.0).size)
        s.clear()
        assertTrue(s.isEmpty)
    }

    @Test fun judgesOnlyTheWakeWord() {
        fun result(conf: Double) = JSONObject("""{"result":[{"word":"asistan","conf":$conf},{"word":"[unk]","conf":0.2}],"text":"asistan [unk]"}""")
        assertEquals(0.9, VoiceService.wakeConfidence(result(0.9)), 0.001)
        assertEquals(0.3, VoiceService.wakeConfidence(result(0.3)), 0.001)
        assertEquals(1.0, VoiceService.wakeConfidence(JSONObject("{}")), 0.001)
    }
}
