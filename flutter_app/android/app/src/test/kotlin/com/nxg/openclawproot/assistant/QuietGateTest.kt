package com.nxg.openclawproot.assistant

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.sin
import kotlin.math.sqrt

class QuietGateTest {
    private val piece = 3200

    private fun noise(size: Int, level: Double, seed: Long = 1): ShortArray {
        val random = Random(seed)
        var hiss = 0.0
        var rumble = 0.0
        // Hiss with a stronger, swinging rumble below it, as measured on the phone.
        return ShortArray(size) {
            hiss = hiss * 0.7 + random.nextGaussian() * level * 0.71
            rumble = rumble * 0.995 + random.nextGaussian() * level * 0.3
            (hiss + rumble).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun split(s: ShortArray) = (0 until s.size / piece).map { s.copyOfRange(it * piece, (it + 1) * piece) }

    /** Marks which pieces of the stream reach the recogniser. */
    private fun passed(stream: ShortArray): Set<Int> {
        val gate = QuietGate()
        val pieces = split(stream)
        val out = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<ShortArray, Boolean>())
        pieces.forEach { out += gate.pass(it) }
        return pieces.indices.filter { pieces[it] in out }.toSet()
    }

    @Test fun aQuietRoomIsNotRecognised() {
        for (level in listOf(1.0, 10.0, 80.0, 400.0)) {
            val share = passed(noise(piece * 1500, level)).size / 1500.0
            assertTrue("noise $level: $share", share < 0.05)
        }
    }

    @Test fun startsBeforeTheSoundAndEndsAfterIt() {
        val stream = noise(piece * 60, 10.0)
        for (i in piece * 20 until piece * 25) stream[i] = (stream[i] + 600 * sin(i * 0.2)).toInt().toShort()
        val kept = passed(stream)
        assertTrue(kept.containsAll((20 - QuietGate.BEFORE until 25 + QuietGate.AFTER - 1).toList()))
        assertFalse(40 in kept)
    }

    @Test fun keepsTheOrderAndNeverRepeatsAPiece() {
        val gate = QuietGate()
        val stream = split(noise(piece * 40, 10.0)).toMutableList()
        stream[20] = ShortArray(piece) { (1000 * sin(it * 0.2)).toInt().toShort() }
        val out = stream.flatMap { gate.pass(it) }.map { p -> stream.indexOfFirst { it === p } }
        assertEquals(out.sorted().distinct(), out)
    }

    @Test fun aClickIsNotSpeech() {
        val stream = noise(piece * 60, 10.0)
        for (i in piece * 30 + 330 until piece * 30 + 600) stream[i] = if (i % 2 == 0) 3000 else -3000
        assertTrue(passed(stream).none { it in 25..45 })
    }

    @Test fun longTalkDoesNotBecomeBackground() {
        val stream = noise(piece * 400, 10.0)
        // Syllables of 0.2 s with short gaps for more than a minute.
        for (p in 20 until 380) if (p % 3 != 2) for (i in p * piece until (p + 1) * piece) stream[i] = (stream[i] + 500 * sin(i * 0.3)).toInt().toShort()
        assertTrue(passed(stream).containsAll((20 until 380).toList()))
    }

    @Test fun learnsANewSteadyNoise() {
        val kept = passed(noise(piece * 100, 10.0) + noise(piece * 900, 60.0))
        assertTrue("start of the noise must be heard", 100 in kept)
        assertTrue(kept.none { it > 700 })
    }

    @Test fun totalSilenceAndEmptyInputAreHarmless() {
        val gate = QuietGate()
        repeat(100) { assertTrue(gate.pass(ShortArray(piece)).isEmpty()) }
        assertTrue(gate.pass(ShortArray(0)).isEmpty())
    }

    /** Uses recorded sentences outside the repository: set SES_KAYITLARI to their folder. */
    @Test fun recordedSentencesPassCompletely() {
        val root = System.getenv("SES_KAYITLARI")
        assumeTrue(root != null)
        val files = File(root!!).listFiles()!!.filter { it.name.startsWith("ses-testi") }
            .flatMap { it.listFiles()!!.filter { f -> f.extension == "wav" } }.sorted()
        assertTrue(files.isNotEmpty())
        val report = StringBuilder()
        for ((gain, hiss) in listOf(1.0 to 3.0, 1.0 to 40.0, 0.3 to 10.0, 0.1 to 10.0, 0.1 to 40.0, 0.05 to 10.0)) {
            var lost = 0; var heard = 0; var fed = 0; var all = 0; var broken = 0
            files.forEachIndexed { n, file ->
                val bytes = file.readBytes()
                val at = String(bytes, Charsets.ISO_8859_1).indexOf("data") + 8
                val voice = ShortArray((bytes.size - at) / 2)
                ByteBuffer.wrap(bytes, at, voice.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(voice)
                val lead = piece * 40 + n * 777 % piece // Sentences do not begin on a piece boundary.
                val stream = noise((lead + voice.size + piece * 60) / piece * piece, hiss, n.toLong())
                for (i in voice.indices) if (lead + i < stream.size) stream[lead + i] = (stream[lead + i] + voice[i] * gain).toInt().coerceIn(-32768, 32767).toShort()
                val kept = passed(stream)
                val voiced = (0 until voice.size / 320).filter { f ->
                    var sum = 0.0
                    for (i in f * 320 until (f + 1) * 320) sum += voice[i].toDouble() * voice[i]
                    sqrt(sum / 320) > 150
                }.map { (lead + it * 320) / piece }.toSet()
                val missing = voiced.count { it !in kept }
                heard += voiced.size; lost += missing; if (missing > 0) broken++
                fed += kept.size; all += stream.size / piece
            }
            report.append("ses x$gain gurultu $hiss: konusma parcasi $heard, kayip $lost, eksik cumle $broken/${files.size}, islenen %${fed * 100 / all}\n")
            if (gain >= 0.3) assertEquals(report.toString(), 0, lost)
        }
        println(report)
    }
}
