package com.nxg.openclawproot.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.nxg.openclawproot.MainActivity
import com.nxg.openclawproot.R
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Gets one large file in as many pieces as it takes. What has arrived stays, so it goes on from there. */
class Fetch(private val url: String, private val size: Long, private val sha256: String, private val note: (String) -> Unit = {}, private val rest: (Int) -> Long = { 2_000L shl it }) {
    enum class End { DONE, STOPPED, NO_CONNECTION, REFUSED, BROKEN }

    /** The server will not give us this file, so asking again does not help. */
    private class Refused(message: String) : IOException(message)

    /** [go] is asked all the time, false ends it. [step] is told how much there is. */
    fun pull(part: File, go: () -> Boolean, step: (Long) -> Unit): End {
        var tries = 0
        if (part.length() > size) part.delete()
        while (part.length() < size) {
            if (!go()) return End.STOPPED
            val before = part.length()
            try {
                if (!piece(part, go, step)) return End.STOPPED
            } catch (e: Refused) {
                note("refused: ${e.message}")
                return End.REFUSED
            } catch (e: IOException) {
                note("interrupted at ${part.length()}: ${e.javaClass.simpleName}")
            }
            if (part.length() >= size) break
            tries = if (part.length() > before) 0 else tries + 1
            if (tries >= TRIES) return End.NO_CONNECTION
            val until = System.nanoTime() + rest(tries) * 1_000_000
            while (System.nanoTime() < until) { if (!go()) return End.STOPPED; Thread.sleep(50) }
        }
        return End.DONE
    }

    /** False when the user stopped it. */
    private fun piece(part: File, go: () -> Boolean, step: (Long) -> Unit): Boolean {
        val have = part.length()
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = WAIT_MS; c.readTimeout = WAIT_MS
            // Android would send the name of the phone.
            c.setRequestProperty("User-Agent", "soriX-AAG")
            c.setRequestProperty("Accept-Encoding", "identity")
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            val code = c.responseCode
            when {
                code == 206 && c.getHeaderField("Content-Range").orEmpty().startsWith("bytes $have-") -> Unit
                // It starts from the beginning whatever we ask for.
                code == 200 -> part.delete()
                code == 408 || code == 429 || code >= 500 -> throw IOException("HTTP $code")
                else -> { if (code == 416 || code == 206) part.delete(); throw Refused("HTTP $code") }
            }
            var there = part.length()
            FileOutputStream(part, true).use { out ->
                c.inputStream.use { from ->
                    val piece = ByteArray(64 * 1024)
                    while (true) {
                        if (!go()) return false
                        val n = from.read(piece)
                        if (n < 0) break
                        if (there + n > size) throw Refused("larger than expected")
                        out.write(piece, 0, n)
                        there += n
                        step(there)
                    }
                }
            }
            return true
        } finally { c.disconnect() }
    }

    /** Whether it is exactly the file we know. A wrong one is deleted, going on from it would never end well. */
    fun check(part: File, go: () -> Boolean = { true }): End {
        val sum = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { from ->
            val piece = ByteArray(1 shl 20)
            while (true) {
                if (!go()) return End.STOPPED
                val n = from.read(piece)
                if (n < 0) break
                sum.update(piece, 0, n)
            }
        }
        if (sum.digest().joinToString("") { "%02x".format(it) } == sha256) return End.DONE
        part.delete()
        return End.BROKEN
    }

    private companion object {
        const val WAIT_MS = 20_000
        const val TRIES = 5
    }
}

/**
 * The language model is too large for the APK, so the user can get it from its public page with one
 * tap. It comes once, is kept over updates and works without the internet from then on.
 */
object ModelStore {
    /** One exact version: a newer file would not fit the layer that was trained on this one. */
    private const val URL = "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0/Qwen3.5-0.8B-Q4_0.gguf"
    const val SIZE = 507_154_688L
    private const val SHA256 = "444406ddd926550c724ec18d5120a9d40ded44908a063b0e66e9a7e5464c652c"
    /** The phone needs some room for itself too. */
    private const val ROOM = 200_000_000L
    private const val PREFS = "assistant_model"
    private const val HIDDEN = "hidden"

    @Volatile private var state = "ready"
    @Volatile private var problem = ""
    @Volatile private var done = 0L
    @Volatile private var hidden = false
    @Volatile private var stopped = false
    @Volatile var working = false
        private set

    private fun part(context: Context) = File(context.filesDir, "mantik/model.yarim")

    /** For the screens. */
    fun map(): Map<String, Any> = mapOf("state" to state, "problem" to problem, "done" to done, "size" to SIZE, "hidden" to hidden)

    /** libmantik.so uses instructions that arm64 phones have since about 2018. On an older one it would only crash. */
    fun fits(cpuinfo: String) = cpuinfo.lines().filter { it.startsWith("Features") }.let { l -> l.isNotEmpty() && l.all { "asimdhp" in it.split(" ") } }

    private val fit by lazy { try { fits(File("/proc/cpuinfo").readText()) } catch (_: IOException) { true } }

    fun refresh(context: Context) {
        if (!working) {
            done = part(context).length()
            state = when { Reason.model(context).length() > 0 -> "ready"; !fit -> "unfit"; done > 0 -> "paused"; else -> "none" }
        }
        hidden = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(HIDDEN, false)
        AssistantEngine.publish()
    }

    /** The user does not want to be asked on the home screen. */
    fun hide(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(HIDDEN, true).apply()
        refresh(context)
    }

    /** Whether the connection costs money, as far as Android knows. */
    fun metered(context: Context): Boolean {
        val net = context.getSystemService(ConnectivityManager::class.java)
        return net.getNetworkCapabilities(net.activeNetwork ?: return false)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
    }

    fun stop() { stopped = true }

    /** Takes minutes, so never on the main thread. [tell] gets the share in percent. */
    fun load(context: Context, mayCost: Boolean, tell: (Int) -> Unit) {
        synchronized(this) { if (working) return; working = true }
        stopped = false; problem = ""; state = "loading"
        AssistantEngine.publish()
        try {
            val file = part(context).apply { parentFile!!.mkdirs() }
            done = file.length()
            if (file.parentFile!!.usableSpace < SIZE - done + ROOM) { problem = "space"; return }
            var costs = false
            var looked = 0L
            var told = 0L
            val go = {
                val now = System.nanoTime()
                // Wi-Fi may end while it runs, and nobody agreed to mobile data.
                if (!mayCost && now - looked > 1_000_000_000) { looked = now; costs = metered(context) }
                !stopped && !costs
            }
            val fetch = Fetch(URL, SIZE, SHA256, { Log.w("ModelStore", it) })
            var end = fetch.pull(file, go) {
                done = it
                val now = System.nanoTime()
                if (now - told > 700_000_000) { told = now; AssistantEngine.publish(); tell((it * 100 / SIZE).toInt()) }
            }
            if (end == Fetch.End.DONE) {
                state = "checking"; AssistantEngine.publish()
                end = fetch.check(file) { !stopped }
            }
            if (end == Fetch.End.DONE && !file.renameTo(Reason.model(context))) problem = "space"
            else problem = when (end) {
                Fetch.End.DONE -> ""
                Fetch.End.STOPPED -> if (costs) "metered" else ""
                Fetch.End.NO_CONNECTION -> "connection"
                Fetch.End.REFUSED -> "refused"
                Fetch.End.BROKEN -> "broken"
            }
        } catch (e: IOException) {
            Log.w("ModelStore", "not loaded", e)
            problem = "space"
        } finally {
            working = false
            refresh(context)
        }
    }

    /** Gives the space back. What was taught stays, only sentences nobody taught are not understood any more. */
    fun delete(context: Context) {
        stop()
        Night.stop()
        Reason.closed()
        Reason.model(context).delete()
        if (!working) part(context).delete()
        problem = ""
        refresh(context)
    }
}

/** Keeps the download alive while the user does something else. */
class ModelService : Service() {
    companion object {
        private const val CHANNEL = "assistant_model"
        private const val NOTICE = 4122
        private const val STOP = "stop"
        private const val MAY_COST = "mayCost"

        fun start(context: Context, mayCost: Boolean) {
            context.startForegroundService(Intent(context, ModelService::class.java).putExtra(MAY_COST, mayCost))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { ModelStore.stop(); if (!ModelStore.working) stopSelf(); return START_NOT_STICKY }
        startForeground(NOTICE, notification(0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (ModelStore.working) return START_NOT_STICKY
        val mayCost = intent?.getBooleanExtra(MAY_COST, false) == true
        val lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sorix:model")
        lock.acquire(6 * 60 * 60_000L)
        Thread({
            try {
                ModelStore.load(applicationContext, mayCost) { getSystemService(NotificationManager::class.java).notify(NOTICE, notification(it)) }
            } finally {
                if (lock.isHeld) lock.release()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }, "model").start()
        return START_NOT_STICKY
    }

    /** Android allows this kind of work for six hours a day and ends the app when it does not stop then. */
    override fun onTimeout(startId: Int, fgsType: Int) { ModelStore.stop(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }

    private fun notification(percent: Int): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, Language.text(this, "Qwen indirme", "Qwen download"), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 6, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 7, Intent(this, ModelService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mark)
            .setContentTitle(Language.text(this, "Qwen indiriliyor", "Downloading Qwen")).setContentText("%$percent".let { if (Language.of(this) == "en") "$percent%" else it })
            .setProgress(100, percent, false).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, Language.text(this, "Duraklat", "Pause"), stop).build()).build()
    }
}
