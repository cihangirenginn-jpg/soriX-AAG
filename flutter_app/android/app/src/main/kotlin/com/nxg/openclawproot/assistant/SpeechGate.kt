package com.nxg.openclawproot.assistant

/**
 * Decides when the microphone must stay muted so the model never hears its own voice.
 * Muted from the first sound of an answer until the answer is over, has been played to
 * the end, and the echo has died away. Also muted while a tool works on the phone: taps
 * and app sounds are not the user speaking.
 */
class SpeechGate {
    companion object {
        /** Speaker latency, room echo and the audio still waiting in the microphone buffer. */
        const val TAIL_MS = 600L
        /** An answer can pause between chunks. Longer than this means its end was lost. */
        const val MAX_GAP_MS = 3000L
    }

    private var answering = false
    private var working = 0
    private var lastSound = Long.MIN_VALUE / 2

    fun onAudio(now: Long) { answering = true; lastSound = now }

    fun onAnswerEnd() { answering = false }

    fun onWorkStart() { working++ }

    /** The model still has to react to the result, so wait for its answer as well. */
    fun onWorkEnd(now: Long) { working--; answering = true; lastSound = now }

    /** [playing] tells whether the speaker still has audio to play. */
    fun muted(now: Long, playing: Boolean): Boolean {
        if (playing) lastSound = now
        if (working > 0) return true
        return now - lastSound < if (answering) MAX_GAP_MS else TAIL_MS
    }
}
