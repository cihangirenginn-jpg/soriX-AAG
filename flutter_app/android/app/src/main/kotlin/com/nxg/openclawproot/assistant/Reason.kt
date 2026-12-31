package com.nxg.openclawproot.assistant

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A small language model that works out what a sentence is about when nothing else here could:
 * "merdivenlerde ışık yanmıyor". It can only pick from the list it was trained on, and the user is
 * asked before anything is done. It runs as a program of its own, only when it is asked: a phone
 * that is short of memory then closes that program and not the assistant. Nothing leaves the phone.
 */
object Reason {
    private const val TAG = "Reason"
    /** Below this it says nothing. Measured on lessons that were hidden from the training. */
    const val SURE = 0.45
    /** Needed when something else already sounded like an answer. */
    const val SURER = 0.7
    private const val THREADS = 4
    private const val LIMIT_MS = 15_000L
    private const val IDLE_MS = 90_000L
    /** Most sentences never need it, so it does not wait long when it was only opened to be ready. */
    private const val WARM_MS = 20_000L
    private const val LONGEST = 160
    private const val STOP = 19
    private const val GO = 18
    /** What the program needs while it runs, with some room for everything else. */
    private const val MEMORY = 1_200L * 1024 * 1024

    /** [words] is a sentence our own rules understand. Empty when the model is sure that nothing was wanted. */
    class Idea(val sure: Double, val words: String)

    /**
     * Everything the program thinks of a sentence. [near] is the sentence of the user that means almost
     * the same, with what it does. [results] are things whose outcome fits, nobody had to teach these.
     */
    class Thought(val sure: Double, val words: String, val near: Pair<Double, String>?, val results: List<Pair<Double, String>>) {
        /** Half sure is enough when the results say the same: two ways of looking that agree. */
        val idea get() = if (sure >= SURE) Idea(sure, words) else if (sure >= HALF && results.take(3).any { it.second == words }) Idea(SURE, words) else null

        /** What it would write into the notebook, where nobody asked for a guess. Measured: 95 of 100 are right. */
        val firm get() = words.takeIf { it.isNotEmpty() && sure >= FIRM } ?: results.firstOrNull()?.takeIf { (words.isNotEmpty() || sure < CHAT) && it.first >= FIRM_FIT }?.second

        /** What is worth a question. Tuned on 156 sentences, then confirmed with 56 others. */
        fun fitting(heard: Boolean = false): List<String> {
            val mine = near?.takeIf { it.first >= SAME }?.second
            val chat = words.isEmpty()
            val least = when {
                chat && sure >= CHAT -> return listOfNotNull(mine)
                chat || heard -> FITS_WELL
                else -> FITS
            }
            val best = results.firstOrNull()?.first ?: 0.0
            return (listOfNotNull(mine) + results.filter { it.first >= least && it.first >= best - BEHIND }.map { it.second }).distinct()
        }
    }

    /** Two sentences that mean the same reach 0.50 to 0.74, unrelated ones never came above 0.42. */
    private const val SAME = 0.5
    private const val CHAT = 0.8
    private const val HALF = 0.3
    private const val FIRM = 0.6
    private const val FIRM_FIT = 0.55
    private const val FITS = 0.4
    private const val FITS_WELL = 0.45
    private const val BEHIND = 0.15

    private val worker = Executors.newSingleThreadExecutor()
    private val clock = Executors.newSingleThreadScheduledExecutor()
    private var program: Process? = null
    private var answers: BufferedReader? = null
    @Volatile private var pid = 0
    @Volatile private var held = false
    /** When it may be closed, in the time of [System.nanoTime]. Only touched by [worker]. */
    private var closeAt = 0L

    fun program(context: Context): String = File(context.applicationInfo.nativeLibraryDir, "libmantik.so").path

    /** The user has taught something or taken it back. A program that is open reads the list again. */
    fun learned(context: Context) {
        val app = context.applicationContext
        worker.execute {
            try {
                Mine.write(app, AssistantEngine.brain(app))
                if (program?.isAlive == true) program!!.outputStream.run { write("\t\n".toByteArray()); flush() }
            } catch (e: IOException) { Log.w(TAG, "not told", e) }
        }
    }

    fun model(context: Context) = File(context.filesDir, "mantik/model.gguf")

    fun available(context: Context) = model(context).length() > 0 && File(context.applicationInfo.nativeLibraryDir, "libmantik.so").exists()

    /** [done] gets null when it has no idea, or could not run. */
    fun ask(context: Context, said: String, done: (Thought?) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            // The user comes first. There is no memory for both.
            Night.stop()
            val began = System.nanoTime()
            // A program that hangs would hold up every later question. Closing it ends the reading below.
            val guard = clock.schedule({ program?.destroyForcibly() }, LIMIT_MS, TimeUnit.MILLISECONDS)
            val idea = try {
                if (program?.isAlive == true || start(app)) {
                    program!!.outputStream.run { write((clean(said) + "\n").toByteArray()); flush() }
                    answers!!.readLine()?.let(::thought)
                } else null
            } catch (e: IOException) {
                Log.w(TAG, "no answer", e)
                null
            }
            guard.cancel(false)
            Log.i(TAG, "${(System.nanoTime() - began) / 1_000_000} ms")
            keep(IDLE_MS)
            done(idea)
        }
    }

    /** Our name was heard. Opening takes seconds, so it begins before we know whether it is needed. */
    fun warm(context: Context) {
        val app = context.applicationContext
        if (!available(app)) return
        worker.execute {
            Night.stop()
            val guard = clock.schedule({ program?.destroyForcibly() }, LIMIT_MS, TimeUnit.MILLISECONDS)
            try {
                if (program?.isAlive != true) start(app)
            } catch (e: IOException) {
                Log.w(TAG, "cannot open", e)
            }
            guard.cancel(false)
            keep(WARM_MS)
        }
    }

    /** Writing down what was said comes first. Measured: opening this at the same time costs every command a third of a second. */
    fun <T> holding(work: () -> T): T {
        held = true
        signal(STOP)
        try {
            return work()
        } finally {
            held = false
            signal(GO)
        }
    }

    private fun signal(what: Int) { pid.takeIf { it > 0 }?.let { android.os.Process.sendSignal(it, what) } }

    private fun keep(ms: Long) {
        val until = System.nanoTime() + ms * 1_000_000
        if (program == null || closeAt - until > 0) return
        closeAt = until
        clock.schedule({ worker.execute { if (System.nanoTime() - closeAt >= 0) stop() } }, ms + 50, TimeUnit.MILLISECONDS)
    }

    fun release() = worker.execute(::stop)

    /** Closes it and waits, because the night school needs the memory. */
    fun closed() { worker.submit(::stop).get(20, TimeUnit.SECONDS) }

    fun roomy(context: Context) = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.availMem >= MEMORY

    private fun start(context: Context): Boolean {
        stop()
        val free = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.availMem
        if (free < MEMORY) { Log.w(TAG, "too little memory: ${free shr 20} MB"); return false }
        val layer = Mine.layer(context)
        Mine.write(context, AssistantEngine.brain(context))
        val p = ProcessBuilder(program(context), model(context).path, layer.path, Mine.asset(context, "sonuc.bin").path,
            Mine.list(context).path, Mine.numbers(context).path, "$THREADS")
            .redirectError(File("/dev/null")).start()
        program = p
        answers = p.inputStream.bufferedReader()
        pid = answers!!.readLine()?.toIntOrNull() ?: return false
        if (held) signal(STOP)
        return answers!!.readLine() == "hazir"
    }

    private fun stop() {
        pid = 0
        program?.destroyForcibly()
        program = null
        answers = null
        closeAt = System.nanoTime()
    }

    /** One line, in the small letters it was trained with. */
    fun clean(said: String) = said.lowercase(java.util.Locale("tr")).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().take(LONGEST)

    fun idea(line: String): Idea? = thought(line)?.idea

    fun thought(line: String): Thought? {
        val part = line.split("\t")
        val sure = part[0].toDoubleOrNull() ?: return null
        if (part.size < 3 || part.size % 3 != 0) return null
        var near: Pair<Double, String>? = null
        val results = mutableListOf<Pair<Double, String>>()
        for (i in 3 until part.size step 3) {
            val alike = part[i + 1].toDoubleOrNull() ?: return null
            if (part[i] == "H") near = alike to part[i + 2] else results += alike to part[i + 2].trim()
        }
        return Thought(sure, part[2].trim(), near, results)
    }
}
