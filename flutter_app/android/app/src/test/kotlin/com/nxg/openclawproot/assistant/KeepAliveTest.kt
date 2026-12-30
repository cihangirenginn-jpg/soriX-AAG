package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepAliveTest {
    @Test fun automaticStartsAreLimited() {
        var starts = emptyList<Long>()
        repeat(StartLimit.MAX) { starts = StartLimit.next(starts, 1_000_000L + it)!! }
        assertNull(StartLimit.next(starts, 1_000_100L))
        assertEquals(1, StartLimit.next(starts, 1_000_100L + StartLimit.WINDOW_MS)!!.size)
    }

    @Test fun clockChangeDoesNotBlockStarting() =
        assertEquals(listOf(500L), StartLimit.next(listOf(9_000_000L, 9_000_001L, 9_000_002L), 500L))

    private fun final(text: String, quiet: Boolean) = StopWord().heard(text, true, quiet)

    @Test fun stopWithWakeWordAlwaysWorks() {
        listOf("asistan dur", "tamam asistan dur", "asistan durdur").forEach { assertTrue(it, final(it, false)) }
    }

    @Test fun bareStopOnlyWhenTheAssistantIsSilent() {
        assertTrue(final("dur", true))
        listOf("dur", "").forEach { assertFalse(it, final(it, false)) }
        listOf("bir dur bakalım", "asistan durumu anlatıyor", "").forEach { assertFalse(it, final(it, true)) }
    }

    @Test fun guessesMustStayTheSame() {
        val word = StopWord()
        assertFalse(word.heard("asistan dur", false, false))
        assertFalse(word.heard("asistan dur", false, false))
        assertFalse(word.heard("asistan durumu", false, false))
        repeat(StopWord.STABLE - 1) { assertFalse(word.heard("asistan dur", false, false)) }
        assertTrue(word.heard("asistan dur", false, false))
        val bare = StopWord()
        repeat(5) { assertFalse(bare.heard("dur", false, true)) }
    }
}
