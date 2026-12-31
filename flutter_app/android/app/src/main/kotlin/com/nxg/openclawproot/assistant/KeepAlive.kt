package com.nxg.openclawproot.assistant

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.nxg.openclawproot.MainActivity
import com.nxg.openclawproot.R
import java.util.concurrent.Executors

/** Allows a few automatic starts in a row, so a start that always fails cannot loop. */
object StartLimit {
    const val MAX = 3
    const val WINDOW_MS = 10 * 60 * 1000L

    /** Returns the start times to remember, or null when it was tried too often. */
    fun next(previous: List<Long>, now: Long): List<Long>? {
        // Times from the future mean the clock was changed: ignore them.
        val recent = previous.filter { it in (now - WINDOW_MS)..now }
        return if (recent.size >= MAX) null else recent + now
    }
}

/**
 * Brings listening back after a reboot, an update or a crash, but only if the user had
 * turned it on. Android forbids opening the microphone from the background, except to an app with
 * a running accessibility service. Without that the service is started through root, and without
 * root the user gets a notification to tap instead.
 */
object KeepAlive {
    private const val TAG = "KeepAlive"
    private const val PREFS = "assistant_keep_alive"
    private const val WANTED = "wanted"
    private const val STARTS = "starts"
    private const val CHANNEL = "assistant_stopped"
    private const val NOTIFICATION_ID = 4108
    const val ACTION_RETRY = "com.nxg.openclawproot.assistant.RETRY"
    private const val RETRY_MS = 15 * 60 * 1000L
    private val worker = Executors.newSingleThreadExecutor()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun wanted(context: Context) = prefs(context).getBoolean(WANTED, false)

    /** Called for the user's own start and stop, never for automatic ones. */
    fun setWanted(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(WANTED, value).remove(STARTS).commit()
        clearNotice(context)
    }

    fun ensure(context: Context, reason: String, done: () -> Unit = {}) {
        val app = context.applicationContext
        worker.execute {
            try {
                if (wanted(app) && !VoiceService.alive) start(app, reason)
            } catch (e: Exception) {
                Log.e(TAG, "automatic start failed", e)
            } finally {
                done()
            }
        }
    }

    private fun start(context: Context, reason: String) {
        val saved = prefs(context).getString(STARTS, "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        val starts = StartLimit.next(saved, System.currentTimeMillis())
        ListenLog.event(context, if (starts == null) "vazgecildi:$reason" else "otomatik:$reason")
        if (starts == null) { retryLater(context); notice(context); return }
        prefs(context).edit().putString(STARTS, starts.joinToString(",")).commit()
        for (launch in listOf(::plainly, ::throughRoot)) {
            if (launch(context)) repeat(50) { if (VoiceService.alive) return; Thread.sleep(100) }
        }
        retryLater(context)
        notice(context)
    }

    private fun plainly(context: Context): Boolean = ScreenService.enabled && try {
        context.startForegroundService(Intent(context, VoiceService::class.java)) != null
    } catch (_: RuntimeException) { false }

    private fun throughRoot(context: Context): Boolean = RootShell.run(
        "am start-foreground-service -n ${context.packageName}/${VoiceService::class.java.name}"
    ).first == 0

    /**
     * Android gives a background service only silence. Starting it once more
     * renews its right to the microphone. Nobody tells us which way helped, so both are used.
     * Returns at once.
     */
    fun renewMicrophone(context: Context) {
        val app = context.applicationContext
        worker.execute { if (wanted(app)) { plainly(app); throughRoot(app) } }
    }

    /** One bad quarter of an hour must not end listening for the whole night. */
    private fun retryLater(context: Context) {
        val intent = PendingIntent.getBroadcast(
            context, 3, Intent(context, BootReceiver::class.java).setAction(ACTION_RETRY), PendingIntent.FLAG_IMMUTABLE
        )
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + RETRY_MS, intent)
    }

    private fun notice(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, Language.text(context, "Asistan durdu", "Assistant stopped"), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(NOTIFICATION_ID, Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_mark)
            .setContentTitle(Language.text(context, "Asistan dinlemiyor", "The assistant is not listening"))
            .setContentText(Language.text(context, "Açıp mikrofona dokunarak yeniden başlat.", "Open the app and tap the microphone to start again."))
            .setContentIntent(open).setAutoCancel(true).build())
    }

    fun clearNotice(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reason = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> "acilis"
            Intent.ACTION_MY_PACKAGE_REPLACED -> "guncelleme"
            KeepAlive.ACTION_RETRY -> "tekrar"
            else -> return
        }
        val pending = goAsync()
        KeepAlive.ensure(context, reason) { pending.finish() }
    }
}
