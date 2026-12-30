package com.nxg.openclawproot.assistant

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue

/** Plays the 24 kHz speech Gemini streams back and knows whether it is still audible. */
class VoicePlayer {
    private companion object {
        const val RATE = 24000
        const val SLICE = RATE * 2 / 25 // 40 ms, so a flush takes effect quickly.
        const val STALL_MS = 500L
    }

    private class Chunk(val pcm: ByteArray, val generation: Int)

    private val queue = LinkedBlockingQueue<Chunk>()
    @Volatile private var running = true
    @Volatile private var generation = 0
    @Volatile private var writing = false
    @Volatile private var written = 0L
    private var lastHead = -1L
    private var headMovedAt = 0L
    private val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA) // Media volume, so "sesi kis" also affects the assistant.
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes(maxOf(RATE, AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)))
        .setTransferMode(AudioTrack.MODE_STREAM).build().apply {
            // A small reserve against network gaps. The default would wait for half a second.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) startThresholdInFrames = RATE / 4
        }

    private val thread = Thread({
        try {
            // Opening and reading apps at the same time must not starve the speaker.
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            track.play()
            while (running) {
                writing = false
                val chunk = queue.take()
                writing = true
                for (i in chunk.pcm.indices step SLICE) {
                    if (!running || chunk.generation != generation) break
                    val n = track.write(chunk.pcm, i, minOf(SLICE, chunk.pcm.size - i))
                    if (n > 0) written += n / 2
                }
            }
        } catch (_: InterruptedException) {
        } catch (e: IllegalStateException) {
            Log.e("VoicePlayer", "playback failed", e)
        } finally {
            track.release()
        }
    }, "voice-player").apply { start() }

    fun play(pcm: ByteArray) { queue.add(Chunk(pcm, generation)) }

    /** True until the speaker has really played everything, measured on the track itself. */
    @Synchronized
    fun playing(): Boolean {
        if (writing || queue.isNotEmpty()) return true
        val head = try { track.playbackHeadPosition.toLong() and 0xffffffffL } catch (_: IllegalStateException) { return false }
        val now = SystemClock.elapsedRealtime()
        if (head != lastHead) { lastHead = head; headMovedAt = now }
        // A counter left over from a flush must not look like endless playback.
        return head < written && now - headMovedAt < STALL_MS
    }

    /** Drops everything not yet played, for when the model is interrupted. */
    @Synchronized
    fun flush() {
        generation++
        queue.clear()
        try { track.pause(); track.flush(); track.play() } catch (_: IllegalStateException) {}
        written = 0
    }

    fun release() {
        running = false
        queue.clear()
        // Silence the last half second too, or it would talk over the next conversation.
        try { track.pause(); track.flush() } catch (_: IllegalStateException) {}
        thread.interrupt()
    }
}
