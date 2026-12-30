package com.nxg.openclawproot.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGateTest {
    private val gate = SpeechGate()

    @Test fun openBeforeAnyAnswer() = assertFalse(gate.muted(1000, false))

    @Test fun staysMutedInPausesOfOneAnswer() {
        gate.onAudio(1000)
        assertTrue(gate.muted(1500, true))
        assertTrue(gate.muted(3500, false))
    }

    @Test fun answerThatArrivedEarlyIsMutedUntilPlayedToTheEnd() {
        gate.onAudio(1000)
        gate.onAnswerEnd()
        assertTrue(gate.muted(6000, true))
        assertTrue(gate.muted(6000 + SpeechGate.TAIL_MS - 1, false))
        assertFalse(gate.muted(6000 + SpeechGate.TAIL_MS, false))
    }

    @Test fun lostEndDoesNotMuteForever() {
        gate.onAudio(1000)
        assertFalse(gate.muted(1000 + SpeechGate.MAX_GAP_MS, false))
    }

    @Test fun staysMutedWhileWorkingAndUntilTheResultIsSpoken() {
        val gate = SpeechGate()
        gate.onWorkStart()
        assertTrue(gate.muted(60_000, false))
        gate.onWorkEnd(60_000)
        assertTrue(gate.muted(62_000, false))
        gate.onAudio(62_500)
        gate.onAnswerEnd()
        assertTrue(gate.muted(62_900, false))
        assertFalse(gate.muted(63_200, false))
    }

    @Test fun overlappingWorkUnmutesOnlyAfterTheLastOne() {
        val gate = SpeechGate()
        gate.onWorkStart(); gate.onWorkStart()
        gate.onWorkEnd(1_000)
        assertTrue(gate.muted(50_000, false))
        gate.onWorkEnd(50_000)
        assertFalse(gate.muted(50_000 + SpeechGate.MAX_GAP_MS, false))
    }
}
