package com.nxg.openclawproot.assistant

/** What the assistant can do. The executor accepts only these, never free-form shell text. */
enum class Action {
    TORCH, WIFI, BLUETOOTH, MOBILE_DATA, AIRPLANE,
    VOLUME_UP, VOLUME_DOWN, VOLUME_SET, MUTE,
    BRIGHTNESS_UP, BRIGHTNESS_DOWN, BRIGHTNESS_SET,
    LOCK, SCREENSHOT, HOME, BACK, BATTERY, TIME, OPEN_APP, REBOOT, POWER_OFF
}

data class Command(
    val action: Action,
    val on: Boolean = false,
    val percent: Int = 0,
    val app: String = ""
) {
    /** Actions that interrupt the phone wait for a tap on the screen. */
    val needsConfirmation: Boolean
        get() = action == Action.REBOOT || action == Action.POWER_OFF
}

/** Turns a Turkish sentence into commands. Pure Kotlin, so it is covered by JVM unit tests. */
object CommandParser {
    const val WAKE_WORD = "asistan"

    private val OPEN = setOf("ac", "acar", "acin", "acsana", "yak", "baslat", "calistir", "etkinlestir")
    private val CLOSE = setOf("kapat", "kapa", "kapatir", "kapatin", "kapatsana", "sondur")
    private val UP = setOf("artir", "arttir", "yukselt", "ac", "cogalt")
    private val DOWN = setOf("azalt", "kis", "dusur", "indir")

    private val UNITS = mapOf(
        "sifir" to 0, "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "bes" to 5,
        "alti" to 6, "yedi" to 7, "sekiz" to 8, "dokuz" to 9
    )
    private val TENS = mapOf(
        "on" to 10, "yirmi" to 20, "otuz" to 30, "kirk" to 40, "elli" to 50,
        "altmis" to 60, "yetmis" to 70, "seksen" to 80, "doksan" to 90, "yuz" to 100
    )

    /** Spoken word stem to the launcher package it opens. */
    private val APPS = linkedMapOf(
        "kamera" to "org.lineageos.aperture",
        "ayarlar" to "com.android.settings",
        "galeri" to "org.lineageos.glimpse",
        "fotograf" to "org.lineageos.glimpse",
        "takvim" to "org.lineageos.etar",
        "hesap" to "com.android.calculator2",
        "rehber" to "com.android.contacts",
        "kisiler" to "com.android.contacts",
        "mesaj" to "com.android.messaging",
        // Softening: "muzik" becomes "muzigi" in the accusative.
        "muzi" to "org.lineageos.twelve",
        "tarayici" to "org.lineageos.jelly",
        "dosya" to "com.android.documentsui",
        "radyo" to "com.caf.fmradio",
        "saat" to "com.android.deskclock"
    )

    /** Lower-cases and folds Turkish letters so typed and spoken text compare equal. */
    fun fold(text: String): String {
        val sb = StringBuilder()
        for (c in text) {
            sb.append(
                when (c) {
                    'I', 'ı', 'İ' -> 'i'
                    'Ş', 'ş' -> 's'
                    'Ç', 'ç' -> 'c'
                    'Ğ', 'ğ' -> 'g'
                    'Ö', 'ö' -> 'o'
                    'Ü', 'ü', 'û' -> 'u'
                    'Â', 'â' -> 'a'
                    'î' -> 'i'
                    else -> if (c.isLetterOrDigit()) c.lowercaseChar() else if (c == '%') '%' else ' '
                }
            )
        }
        return sb.toString().replace("%", " yuzde ").trim().replace(Regex("\\s+"), " ")
    }

    /** Text after the wake word, or null when the wake word was not said. */
    fun afterWakeWord(text: String): String? {
        val words = fold(text).split(" ")
        val i = words.indexOfLast { it == WAKE_WORD }
        return if (i < 0) null else words.drop(i + 1).joinToString(" ")
    }

    /**
     * Parses "feneri ac ve sesi kis" into two commands. Returns an empty list when any
     * part is unclear: doing half of a request is worse than asking again.
     */
    fun parse(text: String): List<Command> {
        val parts = fold(text).split(Regex("\\b(?:ve|sonra)\\b")).map { it.trim() }.filter { it.isNotEmpty() }
        val out = parts.map { parseOne(it) ?: return emptyList() }
        return out
    }

    private fun parseOne(part: String): Command? {
        val w = part.split(" ")
        fun has(vararg stems: String) = stems.any { s -> w.any { it.startsWith(s) } }
        fun word(vararg exact: String) = exact.any { it in w }
        val open = w.any { it in OPEN }
        val close = w.any { it in CLOSE }
        val up = w.any { it in UP }
        val down = w.any { it in DOWN }

        if (part.contains("yeniden baslat")) return Command(Action.REBOOT)
        if (has("telefon", "cihaz") && close) return Command(Action.POWER_OFF)
        if (has("ekran") && has("goruntu")) return Command(Action.SCREENSHOT)
        if (word("ana") && has("ekran", "sayfa")) return Command(Action.HOME)
        if ((has("ekran") && close) || word("kilitle")) return Command(Action.LOCK)
        if (word("geri") && (w.size == 1 || word("don", "git", "gel"))) return Command(Action.BACK)

        toggle(w, open, close)?.let { return it }

        if (has("parlak")) {
            percent(w)?.let { return Command(Action.BRIGHTNESS_SET, percent = it) }
            if (up && !down) return Command(Action.BRIGHTNESS_UP)
            if (down && !up) return Command(Action.BRIGHTNESS_DOWN)
            return null
        }
        if (word("sessiz", "sessize")) return Command(Action.MUTE)
        if (word("ses", "sesi", "sesini")) {
            percent(w)?.let { return Command(Action.VOLUME_SET, percent = it) }
            if (close) return Command(Action.MUTE)
            if (up && !down) return Command(Action.VOLUME_UP)
            if (down && !up) return Command(Action.VOLUME_DOWN)
            return null
        }
        if (word("pil", "pilim", "sarj", "sarjim", "batarya")) return Command(Action.BATTERY)
        if (word("saat") && word("kac")) return Command(Action.TIME)
        if (open && !close) {
            for ((stem, pkg) in APPS) if (has(stem)) return Command(Action.OPEN_APP, app = pkg)
        }
        return null
    }

    private fun toggle(w: List<String>, open: Boolean, close: Boolean): Command? {
        // Both or neither verb present means the request is not a clear on/off.
        if (open == close) return null
        fun has(vararg stems: String) = stems.any { s -> w.any { it.startsWith(s) } }
        val action = when {
            has("fener") -> Action.TORCH
            has("wifi", "kablosuz") || (has("wi") && has("fi")) -> Action.WIFI
            has("bluetooth", "blutut") -> Action.BLUETOOTH
            has("mobil") || "veri" in w || "veriyi" in w -> Action.MOBILE_DATA
            has("ucak") -> Action.AIRPLANE
            else -> return null
        }
        return Command(action, on = open)
    }

    private fun percent(w: List<String>): Int? {
        w.firstNotNullOfOrNull { it.toIntOrNull() }?.let { return it.takeIf { n -> n in 0..100 } }
        val i = w.indexOf("yuzde")
        if (i < 0 || i + 1 >= w.size) return null
        val first = w[i + 1]
        val tens = TENS[first] ?: return UNITS[first]
        val unit = w.getOrNull(i + 2)?.let { UNITS[it] } ?: 0
        return (tens + unit).takeIf { it in 0..100 }
    }

    /**
     * Phrases given to the recogniser. A closed vocabulary is far more accurate on a small model.
     * Vosk silently drops words the model does not know (kablosuz, kamerayı, kilitle...), so only
     * known words belong here. parse() still accepts the others when typed.
     */
    val grammar: List<String> = buildList {
        add(WAKE_WORD)
        for (t in listOf("feneri", "wifi", "mobil veriyi", "uçak modunu", "bluetooth")) {
            add("$t aç"); add("$t kapat")
        }
        for (t in listOf("sesi", "parlaklığı")) {
            add("$t aç"); add("$t artır"); add("$t yükselt"); add("$t azalt"); add("$t kıs"); add("$t düşür")
            for (n in listOf("on", "yirmi", "otuz", "kırk", "elli", "altmış", "yetmiş", "seksen", "doksan", "yüz")) {
                add("$t yüzde $n yap")
            }
        }
        for (a in listOf("kamera", "ayarları", "galeri", "takvimi", "hesap makinesini", "rehberi",
            "mesajları", "müziği", "dosyaları", "radyoyu", "saati")) add("$a aç")
        addAll(listOf(
            "sesi kapat", "sessize al", "ekranı kapat", "ekran görüntüsü al",
            "ana ekrana dön", "ana ekrana git", "geri dön", "geri git", "pil kaç", "şarj kaç",
            "pil yüzde kaç", "saat kaç", "yeniden başlat", "telefonu yeniden başlat", "telefonu kapat",
            "iptal", "ve",
            // Heard here, understood in the second pass: "pile dokun" must not become "pil".
            "dokun", "yaz", "ara"
        ))
    }
}
