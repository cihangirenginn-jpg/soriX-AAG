package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class LoudnessTest {
    private fun tone(size: Int) = ShortArray(3200) { (size * sin(2 * PI * it / 40)).toInt().toShort() }
    private fun ShortArray.top() = maxOf { abs(it.toInt()) }

    @Test fun raisesAQuietVoice() {
        val l = Loudness()
        assertTrue(l.even(tone(2000)).top() in 7_000..22_500)
        repeat(60) { l.even(tone(2000)) }
        assertTrue(l.even(tone(2000)).top() in 19_000..22_500)
    }

    @Test fun leavesALoudVoiceAlone() = assertEquals(24_000.0, Loudness().even(tone(24_000)).top().toDouble(), 100.0)

    @Test fun neverClipsASuddenVoice() {
        val l = Loudness()
        repeat(300) { l.even(tone(20)) }
        assertTrue("silence stays quiet", l.even(tone(20)).top() <= 200)
        assertTrue(l.even(tone(9000)).top() in 19_000..22_500)
    }
}
