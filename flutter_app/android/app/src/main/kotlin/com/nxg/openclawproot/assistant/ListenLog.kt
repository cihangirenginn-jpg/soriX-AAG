package com.nxg.openclawproot.assistant

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Battery and uptime measurements, so "listens all night" is a number and not a guess.
 * Never contains anything that was said.
 */
object ListenLog {
    private const val MAX_BYTES = 1_000_000L
    private const val HEADER = "zaman,acik_sn,olay,pil,yuk_uah,sarjda,ekran,ses_sn,gecen_sn,en_uzun_bosluk_ms,islenen_sn,sessiz_sn,engelli_sn\n"

    /** What happened to the sound since the last line, in milliseconds. */
    class Sound(
        var heard: Long = 0, var longestGap: Long = 0,
        /** Went into the recogniser. The rest was a quiet room. */
        var recognised: Long = 0,
        /** Nothing but zeros, which a working microphone hardly ever delivers. */
        var zeros: Long = 0,
        /** Android said it held the microphone back. */
        var silenced: Long = 0
    )

    /** [Sound.heard] of audio arrived during [passedMs]. Much less means Android held the microphone back. */
    @Synchronized
    fun event(context: Context, name: String, passedMs: Long = 0, sound: Sound = Sound()) {
        try {
            val file = File(context.getExternalFilesDir(null) ?: return, "dinleme2.csv")
            if (file.length() > MAX_BYTES) file.renameTo(File(file.parentFile, "dinleme2-eski.csv"))
            if (!file.exists()) file.writeText(HEADER)
            val battery = context.getSystemService(BatteryManager::class.java)
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            file.appendText(listOf(
                time, SystemClock.elapsedRealtime() / 1000, name,
                battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
                battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
                if (battery.isCharging) 1 else 0,
                if (context.getSystemService(PowerManager::class.java).isInteractive) 1 else 0,
                sound.heard / 1000, passedMs / 1000, sound.longestGap,
                sound.recognised / 1000, sound.zeros / 1000, sound.silenced / 1000
            ).joinToString(",") + "\n")
        } catch (_: Exception) {
            // Measuring must never stop the assistant.
        }
    }
}
