package com.nxg.openclawproot.assistant

import kotlin.math.abs

/**
 * Brings speech to the loudness the recogniser was trained with. Measured on the phone: a voice
 * that arrives at a tenth of the full scale was heard as nothing at all, and the same sound made
 * louder was understood. Quiet moments are not blown up without limit.
 */
class Loudness {
    companion object {
        private const val TARGET = 22_000.0
        private const val MOST = 10.0
        /** Per piece of 0.2 s, so somebody who moves away is followed within seconds. */
        private const val FALL = 0.98
    }

    private var level = TARGET / 4

    fun even(piece: ShortArray): ShortArray {
        if (piece.isEmpty()) return piece
        level = maxOf(loudest(piece).toDouble(), level * FALL)
        val gain = (TARGET / level).coerceIn(1.0, MOST)
        return ShortArray(piece.size) { (piece[it] * gain).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** Without the top few samples: a click is not a voice. */
    private fun loudest(piece: ShortArray): Int {
        val all = IntArray(piece.size) { abs(piece[it].toInt()) }.also { it.sort() }
        return all[all.size - 1 - all.size / 500]
    }
}
