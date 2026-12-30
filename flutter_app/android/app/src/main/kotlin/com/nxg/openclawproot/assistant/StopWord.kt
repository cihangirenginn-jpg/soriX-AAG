package com.nxg.openclawproot.assistant

import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Decides from recognised text whether the user said "asistan dur". */
class StopWord {
    companion object {
        private val stops = setOf("dur", "durdur")
        /** Pieces of 0.2 s a guess must stay the same, so "asistan durumu ..." is not cut off early. */
        const val STABLE = 3
    }

    private var last = ""
    private var same = 0

    /**
     * [final] is false for a guess in the middle of a sentence. A bare "dur" only counts when
     * [quiet], so the assistant's own voice from the speaker cannot stop it.
     */
    fun heard(text: String, final: Boolean, quiet: Boolean): Boolean {
        val words = CommandParser.fold(text).split(" ")
        if (final) {
            last = ""; same = 0
            return words.indices.any { i -> i > 0 && words[i] in stops && words[i - 1] == CommandParser.WAKE_WORD } ||
                quiet && words.size == 1 && words[0] in stops
        }
        same = if (text == last) same + 1 else 1
        last = text
        return same >= STABLE && words.size >= 2 && words.last() in stops && words[words.size - 2] == CommandParser.WAKE_WORD
    }
}

/**
 * Listens for the stop word on the phone while Gemini cannot hear the user. Uses the whole
 * vocabulary: with a short word list the model squeezed ordinary sentences into "asistan dur".
 * That is slower, so it has its own thread and never holds up the microphone.
 */
class StopListener(private val model: Model, private val onStop: () -> Unit) : AutoCloseable {
    private class Piece(val pcm: ByteArray, val quiet: Boolean, val talk: Int)

    private val queue = LinkedBlockingQueue<Piece>(25) // 5 s. Beyond that a stop would come too late anyway.
    @Volatile private var running = true
    @Volatile private var talk = 0
    private val thread = Thread({
        try {
            Recognizer(model, VoiceService.RATE.toFloat()).use { recognizer ->
                var word = StopWord()
                var idle = true
                while (running) {
                    val piece = queue.poll(500, TimeUnit.MILLISECONDS)
                    if (piece == null) {
                        // Do not join words across a pause in which Gemini was listening.
                        if (!idle) { recognizer.reset(); word = StopWord(); idle = true }
                        continue
                    }
                    idle = false
                    if (piece.talk != talk) continue // Said in a conversation that is already over.
                    if (step(recognizer, word, piece.pcm, piece.quiet)) {
                        queue.clear(); recognizer.reset(); word = StopWord()
                        onStop()
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e("StopListener", "stop word unavailable", e)
        }
    }, "stop-word").apply { start() }

    companion object {
        fun step(recognizer: Recognizer, word: StopWord, pcm: ByteArray, quiet: Boolean): Boolean {
            val final = recognizer.acceptWaveForm(pcm, pcm.size)
            val text = JSONObject(if (final) recognizer.result else recognizer.partialResult).optString(if (final) "text" else "partial")
            return word.heard(text, final, quiet)
        }
    }

    fun offer(pcm: ByteArray, quiet: Boolean) { queue.offer(Piece(pcm, quiet, talk)) }

    /** False when the thread died. The owner then has to make a new listener. */
    val working get() = thread.isAlive

    /** Forgets everything heard so far. */
    fun conversationOver() { talk++; queue.clear() }

    /** Waits, because the model must not be freed while the recogniser still uses it. */
    override fun close() {
        running = false
        var interrupted = false
        while (true) try { thread.join(); break } catch (_: InterruptedException) { interrupted = true }
        if (interrupted) Thread.currentThread().interrupt()
    }
}
