package com.nxg.openclawproot.assistant

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ActionResult(val ok: Boolean, val message: String)

/** Runs fixed commands through Magisk's su. Callers pass constants, never user text. */
object RootShell {
    fun run(command: String, timeoutSeconds: Long = 30): Pair<Int, String> {
        val process = try {
            ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return -1 to (e.message ?: "su not found")
        }
        process.outputStream.close()
        // Drain on another thread: a full pipe or an unanswered Magisk prompt must not hang us.
        val out = StringBuffer()
        val reader = Thread {
            try { process.inputStream.bufferedReader().forEachLine { out.append(it).append('\n') } } catch (_: Exception) {}
        }.apply { isDaemon = true; start() }
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return -2 to "timeout"
        }
        reader.join(500)
        return process.exitValue() to out.toString().trim()
    }

    fun granted(): Boolean = run("id -u").let { it.first == 0 && it.second == "0" }
}

class DeviceActions(private val context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun execute(c: Command): ActionResult = try {
        val state = if (c.on) "açıldı" else "kapatıldı"
        when (c.action) {
            Action.TORCH -> { torch(c.on); ActionResult(true, "Fener $state") }
            Action.WIFI -> root("cmd wifi set-wifi-enabled ${if (c.on) "enabled" else "disabled"}", "Wi-Fi $state")
            Action.BLUETOOTH -> root("cmd bluetooth_manager ${onOff(c)}", "Bluetooth $state")
            Action.MOBILE_DATA -> root("cmd phone data ${onOff(c)}", "Mobil veri $state")
            Action.AIRPLANE -> root("cmd connectivity airplane-mode ${onOff(c)}", "Uçak modu $state")
            Action.VOLUME_UP -> volume(volumePercent() + 15)
            Action.VOLUME_DOWN -> volume(volumePercent() - 15)
            Action.VOLUME_SET -> volume(c.percent)
            Action.MUTE -> { volume(0); ActionResult(true, "Ses kapatıldı") }
            Action.BRIGHTNESS_UP -> brightness(brightnessPercent() + 20)
            Action.BRIGHTNESS_DOWN -> brightness(brightnessPercent() - 20)
            Action.BRIGHTNESS_SET -> brightness(c.percent)
            Action.LOCK -> root("input keyevent 223", "Ekran kapatıldı")
            Action.SCREENSHOT -> root("input keyevent 120", "Ekran görüntüsü alındı")
            Action.HOME -> root("input keyevent 3", "Ana ekrana dönüldü")
            Action.BACK -> root("input keyevent 4", "Geri dönüldü")
            Action.BATTERY -> battery()
            Action.TIME -> ActionResult(true, "Saat " + SimpleDateFormat("HH:mm", Locale.ROOT).format(Date()))
            Action.OPEN_APP -> openApp(c.app)
            Action.REBOOT -> root("svc power reboot", "Telefon yeniden başlatılıyor")
            Action.POWER_OFF -> root("svc power shutdown", "Telefon kapatılıyor")
        }
    } catch (e: Exception) {
        ActionResult(false, "Yapılamadı: ${e.message}")
    }

    private fun onOff(c: Command) = if (c.on) "enable" else "disable"

    private fun root(command: String, success: String): ActionResult {
        val (code, out) = RootShell.run(command)
        return when {
            code == 0 && !out.contains("Exception") -> ActionResult(true, success)
            code == -2 -> ActionResult(false, "Root izni cevaplanmadı. Magisk penceresine bak.")
            code == -1 || out.contains("denied", ignoreCase = true) ->
                ActionResult(false, "Root izni yok. Magisk'te izin vermelisin.")
            else -> ActionResult(false, "Komut başarısız: ${out.take(120)}")
        }
    }

    private fun torch(on: Boolean) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = manager.cameraIdList.first {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        manager.setTorchMode(id, on)
    }

    private fun volumePercent(): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max
    }

    private fun volume(target: Int): ActionResult {
        val percent = target.coerceIn(0, 100)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(percent * max / 100f), AudioManager.FLAG_SHOW_UI)
        return ActionResult(true, "Ses yüzde $percent")
    }

    private fun brightnessPercent(): Int =
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) * 100 / 255

    private fun brightness(target: Int): ActionResult {
        // Never go fully dark: the user must still be able to see the screen to undo it.
        val percent = target.coerceIn(5, 100)
        val raw = Math.round(percent * 255 / 100f)
        return root(
            "settings put system screen_brightness_mode 0 && settings put system screen_brightness $raw",
            "Parlaklık yüzde $percent"
        )
    }

    private fun battery(): ActionResult {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return ActionResult(true, "Pil yüzde $level" + if (manager.isCharging) ", şarj oluyor" else "")
    }

    private fun openApp(pkg: String): ActionResult {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return ActionResult(false, "Bu uygulama telefonda yok")
        val label = context.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)) }
        if (AssistantEngine.uiVisible) {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return ActionResult(true, "$label açıldı")
        }
        // Android blocks background activity starts, root does not have that limit.
        return root("am start -n '${intent.component!!.flattenToShortString()}'", "$label açıldı")
    }
}
