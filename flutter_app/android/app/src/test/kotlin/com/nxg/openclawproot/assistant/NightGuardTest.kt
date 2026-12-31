package com.nxg.openclawproot.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.io.OutputStream

class NightGuardTest {
    /** Runs until it is destroyed. */
    private class Endless : Process() {
        @Volatile var ended = false
        override fun exitValue() = if (ended) 0 else throw IllegalThreadStateException()
        override fun waitFor(): Int { while (!ended) Thread.sleep(5); return 0 }
        override fun destroy() { ended = true }
        override fun destroyForcibly(): Process { ended = true; return this }
        override fun getInputStream(): InputStream = InputStream.nullInputStream()
        override fun getErrorStream(): InputStream = InputStream.nullInputStream()
        override fun getOutputStream(): OutputStream = OutputStream.nullOutputStream()
    }

    /** What was not caught here ended the whole app on the phone, listening included. */
    @Test fun `a finished night leaves no error behind`() {
        var error: Throwable? = null
        val guard = Night.guard(Endless(), 60_000)
        guard.setUncaughtExceptionHandler { _, e -> error = e }
        Thread.sleep(50)
        guard.interrupt(); guard.join(5_000)
        assertFalse(guard.isAlive)
        assertNull(error)
    }

    @Test fun `a night that takes too long is ended`() {
        val p = Endless()
        Night.guard(p, 50).join(5_000)
        assertTrue(p.ended)
    }
}
