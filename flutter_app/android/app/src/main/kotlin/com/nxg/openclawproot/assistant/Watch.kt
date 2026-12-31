package com.nxg.openclawproot.assistant

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import java.io.File

/**
 * Notices what the user allowed, and nothing else: see [Source]. It only writes, all thinking waits
 * for the night. Runs while the assistant listens.
 */
object Watch {
    /** Somebody who drags a slider is not finished yet. */
    private const val SETTLED_MS = 4000L
    /** A small correction is no habit. */
    private const val MUCH = 12
    /** What we changed ourselves is not what the user does. */
    private const val OURS_MS = 10_000L
    private val HEADPHONES = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_USB_HEADSET)

    private val main = Handler(Looper.getMainLooper())
    private var trail: Trail? = null
    private var notebook: Notebook? = null
    private var running: Context? = null
    private var brightness = -1
    private var volume = -1
    @Volatile private var oursUntil = 0L

    fun trail(context: Context): Trail = trail ?: synchronized(this) { trail ?: Trail(File(context.applicationContext.filesDir, "beyin/olaylar.jsonl")).also { trail = it } }
    fun notebook(context: Context): Notebook = notebook ?: synchronized(this) { notebook ?: Notebook(File(context.applicationContext.filesDir, "beyin/defter.json")).also { notebook = it } }

    fun ours() { oursUntil = SystemClock.elapsedRealtime() + OURS_MS }

    private fun write(context: Context, what: String, value: Int = -1) = AssistantEngine.quietly { trail(context).add(listOf(Seen(System.currentTimeMillis(), what, value))) }

    private val plugs = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_POWER_CONNECTED) { if (Access.may(context, Source.PLUGS)) write(context, "sarj+") }
            else { main.removeCallbacks(settled); main.postDelayed(settled, SETTLED_MS) }
        }
    }
    private val headphones = object : AudioDeviceCallback() {
        /** Android begins by telling what is connected already. */
        var begun = false
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            val context = running
            if (begun && context != null && added.any { it.isSink && it.type in HEADPHONES } && Access.may(context, Source.PLUGS)) write(context, "kulak+")
            begun = true
        }
    }
    private val slider = object : ContentObserver(main) {
        override fun onChange(self: Boolean) { main.removeCallbacks(settled); main.postDelayed(settled, SETTLED_MS) }
    }

    private fun levels(context: Context): Pair<Int, Int> {
        val audio = context.getSystemService(AudioManager::class.java)
        return Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0) * 100 / 255 to
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    private val settled = Runnable {
        val context = running ?: return@Runnable
        val (light, loud) = levels(context)
        val ours = SystemClock.elapsedRealtime() < oursUntil
        if (Access.may(context, Source.SETTINGS) && !ours) {
            if (kotlin.math.abs(light - brightness) >= MUCH) write(context, if (light < brightness) "parlak-" else "parlak+", light)
            if (kotlin.math.abs(loud - volume) >= MUCH) write(context, if (loud < volume) "ses-" else "ses+", loud)
        }
        if (ours || kotlin.math.abs(light - brightness) >= MUCH) brightness = light
        if (ours || kotlin.math.abs(loud - volume) >= MUCH) volume = loud
    }

    fun start(context: Context) = main.post {
        if (running != null) return@post
        val app = context.applicationContext
        running = app
        levels(app).let { brightness = it.first; volume = it.second }
        val filter = IntentFilter(Intent.ACTION_POWER_CONNECTED).apply { addAction("android.media.VOLUME_CHANGED_ACTION") }
        if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(plugs, filter, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(plugs, filter)
        headphones.begun = false
        app.getSystemService(AudioManager::class.java).registerAudioDeviceCallback(headphones, main)
        app.contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, slider)
        Night.plan(app)
    }

    fun stop() = main.post {
        val app = running ?: return@post
        running = null
        main.removeCallbacks(settled)
        app.unregisterReceiver(plugs)
        app.getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(headphones)
        app.contentResolver.unregisterContentObserver(slider)
    }

    /** What may no longer be known is forgotten at once, not only no longer collected. */
    fun refresh(context: Context) = AssistantEngine.quietly {
        fun off(s: Source) = Access.level(context, s) == Access.OFF
        trail(context).drop {
            it.startsWith("app:") && off(Source.APPS) || (it.startsWith("parlak") || it.startsWith("ses")) && off(Source.SETTINGS) ||
                (it.startsWith("sarj") || it.startsWith("kulak")) && off(Source.PLUGS) || it.startsWith("is:") && off(Source.COMMANDS)
        }
        Night.count(context)
    }

    /** Android itself remembers for some days which app was opened when. Called before thinking. */
    fun collect(context: Context, since: Long, now: Long) {
        if (!Access.may(context, Source.APPS)) return
        val pm = context.packageManager
        val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        val names = HashMap<String, String?>()
        fun name(pkg: String) = names.getOrPut(pkg) {
            // Without an icon it is a part of Android and not an app somebody opens. Banks are nobody's business.
            if (pkg == home || pkg == context.packageName || pm.getLaunchIntentForPackage(pkg) == null) null
            else try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().takeUnless { ScreenRules.blockedApp(pkg, it) } } catch (_: android.content.pm.PackageManager.NameNotFoundException) { null }
        }
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(since, now) ?: return
        val out = mutableListOf<Seen>()
        val e = UsageEvents.Event()
        var front = ""
        while (events.getNextEvent(e)) {
            if (e.eventType != UsageEvents.Event.ACTIVITY_RESUMED || e.packageName == front) continue
            front = e.packageName
            name(front)?.let { out += Seen(e.timeStamp, "app:$it") }
        }
        trail(context).add(out)
    }
}
