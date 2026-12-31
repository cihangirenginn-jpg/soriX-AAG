package com.nxg.openclawproot.assistant

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings

/**
 * What the user lets the assistant see of their day. Everything that watches is off until the user
 * turns it on, one by one. [most] is 1 for reading and 2 when writing makes sense too. Messages,
 * the screen and sounds are not on this list on purpose: nothing here ever records them.
 */
enum class Source(val id: String, val most: Int, val first: Int = 0, val permission: String? = null) {
    /** What was said to the assistant and what it did. This diary is as old as the assistant's memory. */
    COMMANDS("komut", 1, first = 1),
    /** Which app was opened when. Never what was done in it. */
    APPS("uygulama", 1),
    /** Changes of brightness and volume. Writing: a habit the user approved may be done alone. */
    SETTINGS("ayar", 2),
    /** Charger and headphones. */
    PLUGS("sarj", 1),
    CONTACTS("rehber", 1, permission = Manifest.permission.READ_CONTACTS),
    CALENDAR("takvim", 1, permission = Manifest.permission.READ_CALENDAR);
}

object Access {
    private const val PREFS = "assistant_access"
    const val OFF = 0
    const val READ = 1
    const val WRITE = 2

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun level(context: Context, s: Source) = prefs(context).getInt(s.id, s.first).coerceIn(OFF, s.most)

    fun set(context: Context, id: String, level: Int) {
        val s = Source.entries.firstOrNull { it.id == id } ?: return
        prefs(context).edit().putInt(s.id, level.coerceIn(OFF, s.most)).commit()
        if (s == Source.COMMANDS && level == OFF) AssistantEngine.brain(context).clearDiary()
        Watch.refresh(context)
    }

    /** Android remembers the use of apps longer than we may: nothing from before the user deleted it all is read again. */
    fun cleared(context: Context) = prefs(context).getLong("silindi", 0)
    fun clearedNow(context: Context) { prefs(context).edit().putLong("silindi", System.currentTimeMillis()).commit() }

    /** Whether Android agrees too. The user can take that back at any time in the settings of the phone. */
    fun granted(context: Context, s: Source): Boolean = when {
        s == Source.APPS -> context.getSystemService(AppOpsManager::class.java)
            .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        s.permission != null -> context.checkSelfPermission(s.permission) == PackageManager.PERMISSION_GRANTED
        else -> true
    }

    fun may(context: Context, s: Source, level: Int = READ) = level(context, s) >= level && granted(context, s)

    fun usagePage() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun all(context: Context): List<Map<String, Any>> = Source.entries.map {
        mapOf("id" to it.id, "level" to level(context, it), "most" to it.most, "granted" to granted(context, it))
    }
}
