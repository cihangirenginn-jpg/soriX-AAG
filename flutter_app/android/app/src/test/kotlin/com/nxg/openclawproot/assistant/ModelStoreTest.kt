package com.nxg.openclawproot.assistant

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.security.MessageDigest

class ModelStoreTest {
    private val data = ByteArray(3_000_000) { (it * 31 + it / 7).toByte() }
    private val sum = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private val folder = java.nio.file.Files.createTempDirectory("model").toFile()
    private val part = File(folder, "model.yarim")
    private val asked = mutableListOf<String>()
    private val server = ServerSocket(0)

    /** Answers one request after the other with what [answer] makes of the start that was asked for: headers, body and whether to end early. */
    private fun serve(answer: (n: Int, from: Int) -> Pair<String, ByteArray>) = Thread {
        var n = 0
        while (!server.isClosed) try {
            server.accept().use { s ->
                val lines = generateSequence { s.inputStream.line() }.takeWhile { it.isNotEmpty() }.toList()
                val range = lines.firstOrNull { it.startsWith("Range:") }?.substringAfter("bytes=")?.substringBefore("-")
                synchronized(asked) { asked += range ?: "all"; if (lines.none { it == "User-Agent: soriX-AAG" }) asked += "wrong name" }
                val (head, body) = answer(n++, range?.toInt() ?: 0)
                s.outputStream.write((head + "\r\nConnection: close\r\n\r\n").toByteArray()); s.outputStream.write(body); s.outputStream.flush()
            }
        } catch (_: java.io.IOException) { }
    }.apply { isDaemon = true; start() }

    private fun java.io.InputStream.line(): String? {
        val b = StringBuilder()
        while (true) { val c = read(); if (c < 0) return null; if (c == '\n'.code) return b.toString().trimEnd('\r'); b.append(c.toChar()) }
    }

    private fun rest(from: Int) = "HTTP/1.1 206 Partial\r\nContent-Range: bytes $from-${data.size - 1}/${data.size}\r\nContent-Length: ${data.size - from}"
    private fun all() = "HTTP/1.1 200 OK\r\nContent-Length: ${data.size}"
    private fun fetch(size: Int = data.size) = Fetch("http://127.0.0.1:${server.localPort}/m", size.toLong(), sum) { 10 }

    @After fun close() { server.close(); folder.deleteRecursively() }

    @Test fun `a lost connection goes on where it was`() {
        // The first two answers break off in the middle.
        serve { n, from -> (if (from == 0) all() else rest(from)) to data.copyOfRange(from, if (n < 2) from + 900_000 else data.size) }
        assertEquals(Fetch.End.DONE, fetch().pull(part, { true }) { })
        assertEquals(Fetch.End.DONE, fetch().check(part))
        assertArrayEquals(data, part.readBytes())
        assertEquals("all", asked[0]); assertEquals(3, asked.size); assertTrue(asked[2].toInt() > asked[1].toInt())
    }

    @Test fun `pausing keeps what is there and going on finishes it`() {
        serve { _, from -> (if (from == 0) all() else rest(from)) to data.copyOfRange(from, data.size) }
        var have = 0L
        assertEquals(Fetch.End.STOPPED, fetch().pull(part, { have < 1_000_000 }) { have = it })
        assertTrue(part.length() in 1_000_000 until data.size)
        assertEquals(Fetch.End.DONE, fetch().pull(part, { true }) { })
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun `a server that cannot go on starts again`() {
        part.writeBytes(ByteArray(500_000))
        serve { _, _ -> all() to data }
        assertEquals(Fetch.End.DONE, fetch().pull(part, { true }) { })
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun `a wrong file is never kept`() {
        part.writeBytes(ByteArray(data.size))
        assertEquals(Fetch.End.DONE, fetch().pull(part, { true }) { })
        assertEquals(Fetch.End.BROKEN, fetch().check(part))
        assertFalse(part.exists())
    }

    @Test fun `it gives up`() {
        serve { n, _ -> if (n < 5) "HTTP/1.1 503 Busy\r\nContent-Length: 0" to ByteArray(0) else "HTTP/1.1 404 Gone\r\nContent-Length: 0" to ByteArray(0) }
        assertEquals(Fetch.End.NO_CONNECTION, fetch().pull(part, { true }) { })
        assertEquals(5, asked.size)
        assertEquals(Fetch.End.REFUSED, fetch().pull(part, { true }) { })
        assertEquals(6, asked.size)
    }

    @Test fun `more than expected is not written`() {
        serve { _, _ -> all() to data }
        assertEquals(Fetch.End.REFUSED, fetch(1_000_000).pull(part, { true }) { })
        assertTrue(part.length() <= 1_000_000)
    }

    @Test fun `old processors`() {
        assertTrue(ModelStore.fits("processor\t: 0\nFeatures\t: fp asimd aes fphp asimdhp cpuid\n"))
        assertFalse(ModelStore.fits("processor\t: 0\nFeatures\t: fp asimd aes crc32\n"))
    }
}
