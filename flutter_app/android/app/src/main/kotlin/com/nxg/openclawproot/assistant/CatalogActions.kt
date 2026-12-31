package com.nxg.openclawproot.assistant

import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/** Runs the commands of the catalog. Only constants from our own file reach the shell. */
class CatalogActions(private val context: Context) {
    private val tr = Locale("tr")

    fun run(id: String): ActionResult = try {
        val e = Catalog.entries[id]
        when {
            e == null -> ActionResult(false, "Bu komutu tanımıyorum")
            e.kind == 'T' && id.endsWith(".mi") -> state(e)
            id == "cevapla" || id == "reddet" -> shell(e.run, e.answer).let { if (it.ok || it.message.startsWith("Root")) it else ActionResult(false, "Şu an bir çağrı yok") }
            e.kind == 'T' || e.kind == 'S' -> shell(e.run, e.answer)
            // Without these flags an open settings page stays where it is.
            e.kind == 'P' -> shell("am start -f 0x10008000 -a ${e.run}", "${e.answer} açıldı")
            e.kind == 'V' -> volume(e)
            e.kind == 'A' -> ActionResult(true, e.answer)
            e.kind == 'I' -> info(e.run)
            else -> ActionResult(false, "Bu komut burada çalışmaz")
        }
    } catch (e: Exception) {
        ActionResult(false, "Yapılamadı: ${e.message}")
    }

    private fun shell(command: String, done: String): ActionResult {
        val (code, out) = Rootless.run(context, command)
        return when {
            code == -2 -> ActionResult(false, "Root izni cevaplanmadı. Magisk penceresine bak.")
            code == -1 || out.contains("permission denied", ignoreCase = true) -> ActionResult(false, Rootless.missing(context, command) ?: "Root izni yok. Magisk'te izin vermelisin.")
            // "am start" reports a missing page only in its text.
            code != 0 || out.contains("Exception") || out.contains("Error:") -> ActionResult(false, "Bu telefonda yapılamadı")
            else -> ActionResult(true, done)
        }
    }

    private fun state(e: CatalogEntry): ActionResult {
        val (get, yes) = e.run.split(" >> ")
        val (code, out) = Rootless.run(context, get)
        if (code != 0) return ActionResult(false, "${e.answer} durumunu okuyamadım")
        return ActionResult(true, "${e.answer} ${if (out.trim().split(Regex("\\s+")).last() == yes) "açık" else "kapalı"}")
    }

    private fun volume(e: CatalogEntry): ActionResult {
        val audio = context.getSystemService(AudioManager::class.java)
        val (what, change) = e.run.split(":")
        if (what == "mode") {
            return shell("cmd audio set-ringer-mode ${listOf("SILENT", "VIBRATE", "NORMAL")[change.toInt()]}", e.answer)
        }
        val stream = what.toInt()
        val silent = stream in Loud.RINGING && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
        if (silent) {
            if (!Loud.raises(change)) return ActionResult(true, "${e.answer} zaten kapalı")
            // Android refuses a louder ringer while the phone is silent.
            shell("cmd audio set-ringer-mode NORMAL", "").let { if (!it.ok) return it }
        }
        val max = audio.getStreamMaxVolume(stream)
        val now = audio.getStreamVolume(stream) * 100 / max
        val percent = Loud.target(now, change, silent)
        audio.setStreamVolume(stream, Math.round(percent * max / 100f).coerceAtLeast(audio.getStreamMinVolume(stream)), 0)
        return ActionResult(true, "${e.answer} yüzde ${audio.getStreamVolume(stream) * 100 / max}")
    }

    private fun day(shift: Int, pattern: String) =
        SimpleDateFormat(pattern, tr).format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, shift) }.time)

    private fun giga(bytes: Long) = String.format(tr, "%.1f", bytes / 1e9).removeSuffix(",0") + " gigabayt"

    private fun battery() = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))!!

    private fun info(key: String): ActionResult {
        val said = when (key) {
            "tarih" -> "Bugün " + day(0, "d MMMM yyyy, EEEE")
            "gun" -> "Bugün " + day(0, "EEEE")
            "yil" -> day(0, "yyyy") + " yılındayız"
            "ay" -> day(0, "MMMM") + " ayındayız"
            "yarin" -> "Yarın " + day(1, "d MMMM, EEEE")
            "dun" -> "Dün " + day(-1, "d MMMM, EEEE")
            "hafta" -> "Yılın ${LocalDate.now().get(WeekFields.ISO.weekOfWeekBasedYear())}. haftasındayız"
            "yilbasi" -> Calendar.getInstance().run { getActualMaximum(Calendar.DAY_OF_YEAR) - get(Calendar.DAY_OF_YEAR) + 1 }.let { "Yılbaşına $it gün kaldı" }
            "pilsicaklik" -> "Pil ${battery().getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10} derece"
            "pilsaglik" -> when (battery().getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                BatteryManager.BATTERY_HEALTH_GOOD -> "Pil sağlığı iyi görünüyor"
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Pil aşırı ısınmış"
                BatteryManager.BATTERY_HEALTH_COLD -> "Pil çok soğuk"
                BatteryManager.BATTERY_HEALTH_DEAD -> "Pil ömrünü tamamlamış"
                else -> "Telefon pil sağlığını bildirmiyor"
            }
            "pilvolt" -> "Pil " + String.format(tr, "%.1f", battery().getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000.0) + " volt"
            "sarjoluyormu" -> if (context.getSystemService(BatteryManager::class.java).isCharging) "Evet, şarj oluyor"
                else if (battery().getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) "Şarja takılı ama şu an dolmuyor" else "Hayır, şarjda değil"
            "bosalan" -> StatFs(Environment.getDataDirectory().path).let { "${giga(it.availableBytes)} boş yer var" }
            "dolualan" -> StatFs(Environment.getDataDirectory().path).let { "${giga(it.totalBytes - it.availableBytes)} dolu, toplam ${giga(it.totalBytes)}" }
            "bosbellek" -> giga(memory().availMem) + " bellek kullanılabilir"
            "toplambellek" -> "Toplam bellek " + giga(memory().totalMem)
            "agadi" -> Regex("SSID: \"([^\"]+)\"").find(RootShell.run("cmd wifi status").second)?.let { "Bağlı ağ: " + it.groupValues[1] } ?: "Kablosuz ağa bağlı değilsin"
            "ipadresi" -> Regex("inet ([0-9.]+)").find(RootShell.run("ip -4 addr show wlan0").second)?.let { "Yerel adresin " + it.groupValues[1].replace(".", " nokta ") } ?: "Kablosuz ağ adresi yok"
            "internetvarmi" -> context.getSystemService(ConnectivityManager::class.java).run { getNetworkCapabilities(activeNetwork) }
                .let { if (it?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) "Evet, internet var" else "Hayır, internet yok" }
            "androidsurum" -> "Android ${Build.VERSION.RELEASE}"
            "romsurum" -> "LineageOS " + RootShell.run("getprop ro.lineage.build.version").second.ifBlank { Build.DISPLAY }
            "yama" -> "Güvenlik yaması " + SimpleDateFormat("d MMMM yyyy", tr).format(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(Build.VERSION.SECURITY_PATCH)!!)
            "model" -> "Bu telefon ${Build.MANUFACTURER} ${Build.MODEL}"
            "acikkalma" -> (SystemClock.elapsedRealtime() / 60000).let { if (it < 60) "Telefon $it dakikadır açık" else if (it < 2880) "Telefon ${it / 60} saattir açık" else "Telefon ${it / 1440} gündür açık" }
            "cozunurluk" -> context.resources.displayMetrics.let { "Ekran ${it.widthPixels} çarpı ${it.heightPixels} piksel" }
            "parlaklikkac" -> "Parlaklık yüzde ${Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0) * 100 / 255}"
            "seskac" -> context.getSystemService(AudioManager::class.java).run { "Ses yüzde ${getStreamVolume(3) * 100 / getStreamMaxVolume(3)}" }
            "uygsayisi" -> RootShell.run("pm list packages -3 | wc -l").second.trim().let { "Sonradan yüklenmiş $it uygulama var" }
            "siradakialarm" -> context.getSystemService(AlarmManager::class.java).nextAlarmClock
                ?.let { "Sıradaki alarm " + SimpleDateFormat("EEEE HH:mm", tr).format(Date(it.triggerTime)) } ?: "Kurulu alarm yok"
            "zilmodu" -> when (context.getSystemService(AudioManager::class.java).ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Telefon sessizde"
                AudioManager.RINGER_MODE_VIBRATE -> "Telefon titreşimde"
                else -> "Telefon sesli"
            }
            "operator" -> context.getSystemService(TelephonyManager::class.java).networkOperatorName.let { if (it.isNullOrBlank()) "Bağlı bir operatör yok" else "Operatör $it" }
            "islemcisicak" -> RootShell.run("for z in /sys/class/thermal/thermal_zone*; do case \$(cat \$z/type) in cpu*) cat \$z/temp;; esac; done").second.lines()
                .mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }.maxOrNull()?.let { "İşlemci ${if (it > 1000) it / 1000 else it} derece" } ?: "İşlemci sıcaklığını okuyamadım"
            "zar" -> "Zar ${Random.nextInt(1, 7)} geldi"
            "ciftzar" -> "${Random.nextInt(1, 7)} ve ${Random.nextInt(1, 7)} geldi"
            "yazitura" -> if (Random.nextBoolean()) "Yazı geldi" else "Tura geldi"
            "rastgele" -> "${Random.nextInt(1, 101)}"
            "evethayir" -> if (Random.nextBoolean()) "Bence evet" else "Bence hayır"
            else -> return ActionResult(false, "Bunu bilmiyorum")
        }
        return ActionResult(true, said)
    }

    private fun memory() = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
}
