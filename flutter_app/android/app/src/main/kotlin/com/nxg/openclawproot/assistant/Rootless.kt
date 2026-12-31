package com.nxg.openclawproot.assistant

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent

/** A switch in the quick settings. [label] and [toggle] are names of resources in Android's own panel. */
enum class QuickSwitch(val label: String, val toggle: String?, val table: String, val key: String) {
    WIFI("quick_settings_internet_label", "wifi_toggle", "global", "wifi_on"),
    BLUETOOTH("quick_settings_bluetooth_label", "bluetooth_toggle", "global", "bluetooth_on"),
    AIRPLANE("airplane_mode", null, "global", "airplane_mode_on"),
    NIGHT_LIGHT("quick_settings_night_display_label", null, "secure", "night_display_activated");

    companion object {
        /** Android writes 1 for on, 2 for on during airplane mode and 3 for off because of it. */
        fun on(value: String?) = value == "1" || value == "2"
    }
}

/** What one of our fixed shell commands does, so that it can be done without a shell. */
sealed class Plain {
    data class Put(val table: String, val key: String, val value: String) : Plain()
    data class Get(val table: String, val key: String) : Plain()
    /** A key that Android offers to an accessibility service. */
    data class Global(val action: Int) : Plain()
    data class Media(val code: Int) : Plain()
    data class Quick(val switch: QuickSwitch, val on: Boolean) : Plain()
    data class Ringer(val mode: Int) : Plain()
    data class Quiet(val on: Boolean) : Plain()
    data class Open(
        val action: String? = null, val component: String? = null, val flags: Int = 0, val type: String? = null,
        val data: String? = null, val extras: Map<String, Any> = emptyMap()
    ) : Plain()

    companion object {
        private const val DISMISS_SHADE = 15 // GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE, Android 12
        private val fixed: Map<String, Plain> = mapOf(
            "input keyevent 3" to Global(AccessibilityService.GLOBAL_ACTION_HOME),
            "input keyevent 4" to Global(AccessibilityService.GLOBAL_ACTION_BACK),
            "input keyevent 120" to Global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT),
            "input keyevent 223" to Global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN),
            "cmd statusbar expand-notifications" to Global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS),
            "cmd statusbar expand-settings" to Global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS),
            "cmd statusbar collapse" to Global(DISMISS_SHADE),
            "cmd wifi set-wifi-enabled enabled" to Quick(QuickSwitch.WIFI, true),
            "cmd wifi set-wifi-enabled disabled" to Quick(QuickSwitch.WIFI, false),
            "cmd bluetooth_manager enable" to Quick(QuickSwitch.BLUETOOTH, true),
            "cmd bluetooth_manager disable" to Quick(QuickSwitch.BLUETOOTH, false),
            "cmd connectivity airplane-mode enable" to Quick(QuickSwitch.AIRPLANE, true),
            "cmd connectivity airplane-mode disable" to Quick(QuickSwitch.AIRPLANE, false),
            "cmd audio set-ringer-mode SILENT" to Ringer(AudioManager.RINGER_MODE_SILENT),
            "cmd audio set-ringer-mode VIBRATE" to Ringer(AudioManager.RINGER_MODE_VIBRATE),
            "cmd audio set-ringer-mode NORMAL" to Ringer(AudioManager.RINGER_MODE_NORMAL),
            "cmd notification set_dnd priority" to Quiet(true),
            "cmd notification set_dnd off" to Quiet(false)
        ) + listOf(87, 88, 89, 90, 126, 127).associate { "input keyevent $it" to Media(it) }
        private val put = Regex("settings put (system|secure|global) (\\w+) ([\\w.]+)")
        private val get = Regex("settings get (system|secure|global) (\\w+)")

        /** The steps of [command], or null when any part of it is only possible in a shell. */
        fun of(command: String): List<Plain>? = command.split(" && ").map { one(it.trim()) ?: return null }

        private fun one(command: String): Plain? {
            fixed[command]?.let { return it }
            put.matchEntire(command)?.let { return Put(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
            get.matchEntire(command)?.let { return Get(it.groupValues[1], it.groupValues[2]) }
            return if (command.startsWith("am start ")) open(command.removePrefix("am start ").trim().split(Regex("\\s+"))) else null
        }

        private fun open(words: List<String>): Plain? {
            var result = Open()
            var i = 0
            fun next() = words.getOrNull(++i)
            while (i < words.size) {
                result = when (words[i]) {
                    "-a" -> result.copy(action = next() ?: return null)
                    "-n" -> result.copy(component = next()?.trim('\'') ?: return null)
                    "-t" -> result.copy(type = next() ?: return null)
                    "-d" -> result.copy(data = next() ?: return null)
                    "-f" -> result.copy(flags = next()?.removePrefix("0x")?.toIntOrNull(16) ?: return null)
                    "--ei" -> result.copy(extras = result.extras + ((next() ?: return null) to (next()?.toIntOrNull() ?: return null)))
                    "--ez" -> result.copy(extras = result.extras + ((next() ?: return null) to (next()?.toBooleanStrictOrNull() ?: return null)))
                    else -> return null
                }
                i++
            }
            return result.takeIf { it.action != null || it.component != null }
        }
    }
}

/**
 * Runs our fixed commands with the permissions the user gave to the app, and only when that is not
 * possible through root. Callers pass constants, never user text.
 */
object Rootless {
    private const val DONE = 0
    private const val FAILED = 1

    fun run(context: Context, command: String): Pair<Int, String> = plainly(context, command) ?: RootShell.run(command)

    /** Null when it did not work without root. Every step may safely be done again through root. */
    private fun plainly(context: Context, command: String): Pair<Int, String>? {
        val out = mutableListOf<String>()
        for (step in Plain.of(command) ?: return null) {
            out += try { act(context, step) } catch (_: ActivityNotFoundException) {
                return FAILED to "Error: no such page" // Root would not find it either.
            } catch (_: RuntimeException) { null } ?: return null
        }
        return DONE to out.filter { it.isNotEmpty() }.joinToString("\n")
    }

    /** The output of the step, or null when it is not allowed. */
    private fun act(context: Context, step: Plain): String? {
        val service = ScreenService.instance
        return when (step) {
            is Plain.Get -> read(context, step.table, step.key) ?: "null"
            is Plain.Put -> {
                val written = try { write(context, step) } catch (_: RuntimeException) { false }
                val light = QuickSwitch.NIGHT_LIGHT
                "".takeIf { written || step.key == light.key && service?.press(light, step.value == "1") == true }
            }
            is Plain.Global -> "".takeIf { service?.performGlobalAction(step.action) == true }
            is Plain.Quick -> "".takeIf { service?.press(step.switch, step.on) == true }
            is Plain.Media -> {
                val audio = context.getSystemService(AudioManager::class.java)
                val now = SystemClock.uptimeMillis()
                for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(now, now, action, step.code, 0))
                ""
            }
            is Plain.Ringer -> {
                val audio = context.getSystemService(AudioManager::class.java)
                audio.ringerMode = step.mode
                "".takeIf { soon { audio.ringerMode == step.mode } }
            }
            is Plain.Quiet -> {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (!manager.isNotificationPolicyAccessGranted) return null
                manager.setInterruptionFilter(if (step.on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
                // Newer Androids only end the quiet that we began ourselves.
                "".takeIf { soon { (read(context, "global", "zen_mode") ?: "0") != "0" == step.on } }
            }
            is Plain.Open -> {
                val from = opener(context) ?: return null
                val intent = Intent(step.action).addFlags(step.flags or Intent.FLAG_ACTIVITY_NEW_TASK)
                step.component?.let { intent.component = ComponentName.unflattenFromString(it) ?: return null }
                intent.setDataAndType(step.data?.let(Uri::parse), step.type)
                step.extras.forEach { (k, v) -> if (v is Int) intent.putExtra(k, v) else intent.putExtra(k, v as Boolean) }
                from.startActivity(intent)
                ""
            }
        }
    }

    /** Android ignores a page opened from the background, except from an accessibility service. */
    private fun opener(context: Context): Context? = ScreenService.instance ?: context.takeIf { AssistantEngine.uiVisible }

    fun read(context: Context, table: String, key: String): String? = context.contentResolver.let {
        when (table) {
            "system" -> Settings.System.getString(it, key)
            "secure" -> Settings.Secure.getString(it, key)
            else -> Settings.Global.getString(it, key)
        }
    }

    private fun write(context: Context, step: Plain.Put): Boolean = context.contentResolver.let {
        when (step.table) {
            "system" -> Settings.System.canWrite(context) && Settings.System.putString(it, step.key, step.value)
            "secure" -> Settings.Secure.putString(it, step.key, step.value)
            else -> Settings.Global.putString(it, step.key, step.value)
        }
    }

    private fun soon(done: () -> Boolean): Boolean {
        repeat(10) { if (done()) return true; Thread.sleep(100) }
        return done()
    }

    /**
     * There is no root and [command] did not work: which permission would help? Opens its page.
     * Null when only root can do it.
     */
    fun missing(context: Context, command: String): String? {
        for (step in Plain.of(command).orEmpty()) when (step) {
            is Plain.Put -> if (step.table == "system" && !Settings.System.canWrite(context)) return ask(context,
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")), "Sistem ayarlarını değiştirme")
            is Plain.Ringer, is Plain.Quiet -> if (!context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
                return ask(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "Rahatsız etme erişimi")
            is Plain.Global, is Plain.Quick, is Plain.Open -> if (ScreenService.instance == null) return "Ekran kontrolü kapalı. soriX-AAG'de parmak simgesinden aç."
            else -> {}
        }
        return null
    }

    private fun ask(context: Context, page: Intent, name: String): String {
        val opened = try {
            opener(context)?.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) != null
        } catch (_: RuntimeException) { false }
        return "\"$name\" izni gerekiyor. " + if (opened) "Sayfasını açtım, izin verip yeniden söyle." else "Ayarlardan soriX-AAG'ye bu izni ver."
    }
}

/** How loud a spoken change makes it, in percent. */
object Loud {
    const val STEP = 20
    /** While silent these two cannot be made louder: Android wants the ringer switched on first. */
    val RINGING = setOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION)

    fun raises(change: String) = change == "+" || (change.toIntOrNull() ?: 0) > 0

    /** [woken]: the ringer was silent until a moment ago, so its old volume is already louder. */
    fun target(now: Int, change: String, woken: Boolean) = when (change) {
        "+" -> if (woken) maxOf(now, STEP) else now + STEP
        "-" -> now - STEP
        else -> change.toInt()
    }.coerceIn(0, 100)
}
