package com.nxg.openclawproot.assistant

import kotlin.math.sqrt

/**
 * Keeps silence away from the speech recogniser, which costs far more battery than the
 * microphone. Compares each piece of sound with the background noise of the room, so it
 * needs no fixed volume and errs on the side of listening. Looks only at how much the sound
 * changes from sample to sample: measured on a real phone, the low rumble of the microphone
 * swings by three times all night long, while the higher part, where speech is clear, is steady.
 */
class QuietGate {
    companion object {
        private const val FRAME = 320 // 20 ms at 16 kHz
        /** Louder than this many times the background counts as a possible voice. */
        private const val RATIO = 2.0
        /** Below this is the noise of the microphone itself. */
        private const val MIN_LEVEL = 3.0
        /** The background estimate rises this much per piece, so a new fan is learned in seconds. */
        private const val RISE = 1.02
        /** One silent moment does not mean the room is that quiet, so follow it down slowly. */
        private const val FALL = 0.2
        /** Pieces of 0.2 s kept from before the first sound: a word can begin very softly. */
        const val BEFORE = 3
        /** Pieces that still pass after the last sound. The recogniser needs a pause to end a sentence. */
        const val AFTER = 10
    }

    private val waiting = ArrayDeque<ShortArray>()
    private var background = -1.0
    private var before = 0.0 // The last sample of the piece before.
    private var left = 0

    val open: Boolean get() = left > 0

    /** The pieces to recognise now, oldest first. Empty while the room is quiet. */
    fun pass(piece: ShortArray): List<ShortArray> {
        if (piece.isEmpty()) return emptyList()
        var low = Double.MAX_VALUE
        var high = 0.0
        var second = 0.0 // One loud frame is a click. A syllable fills at least two.
        for (start in piece.indices step FRAME) {
            val end = minOf(start + FRAME, piece.size)
            var sum = 0.0
            for (i in start until end) {
                val step = piece[i] - before
                before = piece[i].toDouble()
                sum += step * step
            }
            val level = sqrt(sum / (end - start))
            low = minOf(low, level)
            if (level > high) { second = high; high = level } else second = maxOf(second, level)
        }
        background = when {
            background < 0 -> low
            low < background -> background + (low - background) * FALL
            else -> minOf(low, background * RISE + 0.02)
        }
        if (second > maxOf(background * RATIO, MIN_LEVEL)) left = AFTER else if (left > 0) left--
        if (left > 0) {
            val out = waiting.toList() + listOf(piece)
            waiting.clear()
            return out
        }
        waiting.addLast(piece)
        if (waiting.size > BEFORE) waiting.removeFirst()
        return emptyList()
    }

    fun reset() { waiting.clear(); left = 0 }
}
