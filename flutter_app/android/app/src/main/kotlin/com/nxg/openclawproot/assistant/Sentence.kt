package com.nxg.openclawproot.assistant

/**
 * The sound of the sentence being recognised. Keeps the newest [maxBytes], so a question
 * asked after minutes of talk in the room is still complete.
 */
class Sentence(private val maxBytes: Int = VoiceService.RATE * 2 * 12) {
    private val parts = ArrayDeque<ByteArray>()
    private var size = 0
    private var fed = 0L // Bytes the recogniser got since it was created: its word times count from there.

    val isEmpty get() = parts.isEmpty()

    fun add(pcm: ByteArray) {
        parts.addLast(pcm)
        size += pcm.size
        fed += pcm.size
        while (size > maxBytes && parts.size > 1) size -= parts.removeFirst().size
    }

    /** What was said from [seconds] on, counted from the start of the recogniser. */
    fun from(seconds: Double): ByteArray {
        val all = ByteArray(size)
        var at = 0
        for (p in parts) { p.copyInto(all, at); at += p.size }
        val start = (seconds * VoiceService.RATE).toLong() * 2 - (fed - size)
        return all.copyOfRange(start.coerceIn(0, size.toLong()).toInt(), size)
    }

    fun clear() { parts.clear(); size = 0 }
}
