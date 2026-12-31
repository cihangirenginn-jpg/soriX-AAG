package com.nxg.openclawproot.assistant

/** Something that needs one more word before it can be done: "wifi" alone says neither on nor off. */
enum class Topic(val word: String, val question: String) {
    TORCH("feneri", "Feneri açayım mı, kapatayım mı?"),
    WIFI("wifi", "Wi-Fi açılsın mı, kapansın mı?"),
    BLUETOOTH("bluetooth", "Bluetooth açılsın mı, kapansın mı?"),
    MOBILE_DATA("mobil veriyi", "Mobil veri açılsın mı, kapansın mı?"),
    AIRPLANE("uçak modunu", "Uçak modu açılsın mı, kapansın mı?"),
    VOLUME("sesi", "Sesi açayım mı, kısayım mı?"),
    BRIGHTNESS("parlaklığı", "Parlaklığı artırayım mı, azaltayım mı?")
}

/** What a sentence asks for: steps to do, or a topic to ask about, or neither. */
data class Meaning(val steps: List<LocalTask> = emptyList(), val ask: Topic? = null)

/** What was just said and done, so "biraz daha" and "kapat" make sense. */
data class Before(val last: Command? = null, val asked: Topic? = null, val run: String? = null)

/**
 * Turns everyday Turkish into the steps [LocalParser] knows: "ışığı yakar mısın", "ses çok
 * yüksek", "feneri aç sesi kıs". Every word of a clause must be accounted for. An unknown word
 * means the sentence is about something else, and doing nothing is better than a wrong guess.
 * Pure Kotlin, measured against the sentences in src/test/resources.
 */
object Understanding {
    private val VERBS = listOf(
        "ac", "yak", "baslat", "calistir", "etkinlestir", "baglan", "kapat", "kapa", "sondur", "kes",
        "artir", "arttir", "yukselt", "cogalt", "aydinlat", "azalt", "kis", "dusur", "indir", "karart",
        "yap", "getir", "ayarla", "cikar", "al", "sok", "kilitle", "cek", "don", "git", "gid", "gel", "gec", "gir", "goster",
        "bak", "soyle", "dokun", "bas", "tikla", "sec", "kaydir", "in", "cik", "kur", "uyandir", "kaldir", "ver", "hatirlat",
        "tut", "ara", "birak", "cal"
    ).sortedByDescending { it.length }
    private val POLITE = Regex("(y?[aeiu]bilir(sin|siniz)?|[aeiu]?r|s[ae]n[ae]|[iu]ver(ir|sene)?|y?[ae]l[iu]m)?")
    private val PLURAL = Regex("y?[iu]n([iu]z)?")
    private val AND_THEN = Regex("y?[iu]p")
    private val NOT = Regex("m[ae](y[iu]n([iu]z)?|s[iu]n|n[iu]?|s[ae]n[ae]|zs[iu]n)?")
    private val REFUSE = setOf("istemiyorum", "istemem", "sakin", "gerek", "vazgectim")
    private val PARTICLE = setOf("mi", "mu", "misin", "musun", "misiniz", "musunuz", "miyiz", "muyuz", "lutfen", "artik")
    private val FILLER = PARTICLE + setOf("bana", "benim", "acaba", "hemen", "simdi", "hadi", "haydi", "su", "bi", "biraz", "azicik",
        "birazcik", "daha", "ya", "once", "telefonun", "telefonumun", "canim", "de", "da", "beni", "bize", "sen",
        "rica", "etsem", "ederim", "zahmet", "zahmetse", "sunun", "sorix", "bakalim")
    private val JOIN = setOf("ve", "sonra", "ardindan")
    private val UNIT = Regex("(saat|dakika|dakka|saniye)(l[iu][kg][iu]?)?")

    private val ON = setOf("ac", "yak", "baslat", "calistir", "etkinlestir", "baglan")
    private val OFF = setOf("kapat", "kapa", "sondur", "kes")
    private val UP = setOf("ac", "artir", "arttir", "yukselt", "cogalt", "aydinlat")
    private val DOWN = setOf("azalt", "kis", "dusur", "indir", "karart")
    private val SET = setOf("yap", "getir", "ayarla", "indir", "dusur", "cikar", "al", "ac", "yukselt", "cek")
    private val MUCH = setOf("cok", "fazla", "asiri", "hic", "iyi", "iyice", "bu", "oldu", "geliyor", "seviyesini", "seviyesi")
    private val TOP = setOf("sonuna", "sonuna kadar", "full", "ful", "fulle", "maksimum", "maksimuma", "tamamen")

    /** The bare verb of "acar", "acabilir", "acsana", or null. The second value is true for "acip". */
    private fun verb(word: String): Pair<String, Boolean>? {
        for (v in VERBS) if (word.startsWith(v)) {
            val rest = word.drop(v.length)
            val root = if (v == "gid") "git" else v
            if (AND_THEN.matches(rest)) return root to true
            if ((v != "gid" || rest.isNotEmpty()) && POLITE.matches(rest)) return root to false
            if ((v == "ac" || v == "kapat") && PLURAL.matches(rest)) return root to false
        }
        // "tiklar", "soyler" and "arar" already end in a vowel; "yukseltir" does not change.
        return null
    }

    fun bare(word: String) = verb(word)?.first

    /** "Açılma" is how a quick "açma" is written down, and "açılmasın" is a no as well. */
    private val SHUT = Regex("(acil|kapan|kapatil)m[ae](s[iu]n|na|n)?")

    fun negated(word: String) = SHUT.matches(word) || VERBS.any { v -> v != "ara" && v != "gid" && word.startsWith(v) && NOT.matches(word.drop(v.length)) }

    /** "Tarayici" alone asks for the app. Only for a sentence that was meant for us. */
    fun appNamed(text: String): LocalTask? {
        val name = CommandParser.fold(text)
        // Said to us and heard well, but no title on the screen: then it is the question.
        if (name in POWER) return device(Action.BATTERY)
        // "Saat" and "hesap" are more often a question than an app.
        if (name.isEmpty() || " " in name || name in setOf("saat", "hesap", "mesaj")) return null
        return CommandParser.parse("$name ac").singleOrNull()?.takeIf { it.action == Action.OPEN_APP }?.let { LocalTask.Device(it) }
    }

    /** Whether the sentence ends as a clean request: "sistemi dokun", "degistirmek istiyorum". */
    fun asks(text: String) = CommandParser.fold(text).split(" ").last().let { it in VERBS || it == "istiyorum" }

    /** Whether somebody says not to do something: "konumu kapatma". */
    fun refuses(text: String): Boolean {
        val w = CommandParser.fold(text).split(" ")
        if (w.any { it in REFUSE || negated(it) || IntentModel.refused(it) }) return true
        return halfRefused(text)
    }

    /** "kapat mi" is no Turkish. It is how the voice model hears "kapatma". */
    fun halfRefused(text: String): Boolean {
        val w = CommandParser.fold(text).split(" ")
        return w.zipWithNext().any { (v, q) -> (q == "mi" || q == "mu") && (v in ON || v in OFF || v == "goster" || v == "durdur") }
    }

    /** One typed word is a whole request. A spoken one may be the half of "pile dokun". */
    fun typed(text: String) = if (CommandParser.fold(text) in POWER) "pil kaç" else text

    private val SKY = setOf("hava", "havasi", "nasil", "nasilmis", "durumu", "durumunu", "bugun", "yarin", "simdi", "olacak", "kac", "derece", "goster", "soyle", "ne", "bana", "ilcesinde", "ilinde", "sehrinde",
        "durumuna", "bak", "bakar", "mi", "mu", "var", "yagacak", "yagar", "yagiyor", "olur")
    private val RAIN = setOf("yagmur", "kar")
    private val DAYS = setOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar", "hafta", "haftaya", "sonu", "gunu")
    private val HERE = setOf("da", "de", "ta", "te")
    private val PLACE = Regex(".{2,}([dt][ae]|n?[iu]n)")

    /** "Kayseri'de hava nasıl", "cumartesi hava nasıl olacak": the weather of a place or a day somebody named. It is searched on the internet. */
    private fun weather(tokens: List<String>, f: List<String>): LocalTask? {
        val w = f.flatMap { it.split(" ") }
        if (w[0].startsWith("internet")) return null
        val rain = w.firstOrNull { it in RAIN }?.takeIf { w.any { v -> v.startsWith("yag") && v !in RAIN } || "var" in w && ("mi" in w || "mu" in w) }
        val report = w.any { it.startsWith("durumu") } || rain != null
        if (rain == null && w.none { it == "hava" || it == "havasi" } || !report && w.none { it.startsWith("nasil") || it == "derece" }) return null
        val days = w.filter { it in DAYS }
        val place = w.filter { it !in SKY && it !in FILLER && it !in RAIN && it !in DAYS && it !in HERE }
        // The place comes first. "Hava durumu yanlış çıktı" is a complaint.
        if (w.drop(w.indexOfFirst { it == "hava" || it == "havasi" || it == rain }).any { it in place || it in days }) return null
        if (place.size > 3 || w.size > 9 || place.isEmpty() && (days.isEmpty() || days == listOf("gunu"))) return null
        if (!report && place.isNotEmpty() && place.none(PLACE::matches) && w.none { it in HERE }) return null
        // "Konya'da": only the name is looked for.
        val said = tokens.map { it.substringBefore('\'').substringBefore('’') }.filter { CommandParser.fold(it) in place || CommandParser.fold(it) in days }
        return LocalTask.Web((said + (if ("yarin" in w) listOf("yarın") else emptyList()) + "hava durumu").joinToString(" "))
    }

    private val NEW = Regex("(indir|yukle|kur)(mek|mak|mem|mam|ecegim|yecegim|acagim|elim|yelim|alim|eyim|yeyim|ayim)?")
    private val PROGRAM = Regex("(uygulama|program|oyun)(yi|i|u|lar|lari)?")

    /** "Uygulama indirmek istiyorum" without a name: the shop is where that begins. */
    private fun shopping(f: List<String>): Boolean {
        val w = f.filter { it !in FILLER && it !in setOf("yeni", "bir", "istiyorum", "lazim", "telefona", "baska") }
        return w.size == 2 && PROGRAM.matches(w[0]) && NEW.matches(w[1])
    }

    /** [now] is the minute of the day, needed only for "yarin". */
    fun of(text: String, numbered: Boolean = false, before: Before = Before(), now: Int = 0): Meaning {
        val tokens = text.trim().split(Regex("\\s+")).filter { CommandParser.fold(it).isNotEmpty() }
        if (tokens.isEmpty()) return Meaning()
        val f = tokens.map(CommandParser::fold)
        moved(f)?.let { return Meaning(listOf(it)) }
        Use.of(text)?.let { return Meaning(listOf(LocalTask.Open(it))) }
        weather(tokens, f)?.let { return Meaning(listOf(it)) }
        if (shopping(f)) return Meaning(listOf(LocalTask.Open(Use.STORE)))
        val strict = LocalParser.parse(text, numbered)
        // Free text is passed on as it was said.
        if (strict.singleOrNull() is LocalTask.Type) return Meaning(IntentModel.command(text)?.let { listOf(catalog(it)) } ?: strict)
        if (f.first().startsWith("internet") && tokens.size > 2) {
            IntentModel.command(text)?.let { return Meaning(listOf(catalog(it))) }
            web(tokens, f)?.let { return Meaning(listOf(it)) }
        }
        if (f.any { it in REFUSE || negated(it) }) {
            // "dokunma seslerini kapat", "zil calmasin": only when the catalog knows exactly this.
            return IntentModel.command(text)?.let { Meaning(listOf(catalog(it))) } ?: Meaning()
        }

        followUp(f, before)?.let { return Meaning(listOf(LocalTask.Device(it))) }
        before.run?.takeIf { it.endsWith(".on") || it.endsWith(".off") }?.let { id ->
            val v = f.filter { it !in FILLER }.singleOrNull()?.let(::verb)?.first
            val name = id.substringBeforeLast('.')
            if (v in OFF) return Meaning(listOf(LocalTask.Run("$name.off")))
            if (v in ON) return Meaning(listOf(LocalTask.Run("$name.on")))
            if (f == listOf("geri", "al")) return Meaning(listOf(LocalTask.Run(name + if (id.endsWith(".on")) ".off" else ".on")))
        }
        before.asked?.let { topic ->
            val answer = tokens.map { when (CommandParser.fold(it)) { "acilsin", "acik" -> "aç"; "kapansin", "kapali" -> "kapat"; else -> it } }
            if (tokens.size <= 4) clauses(listOf(topic.word) + answer, false, now)?.let { return Meaning(it) }
        }
        val split = split(tokens)
        val steps = if (rebooting(f)) listOf(device(Action.REBOOT)) else clauses(tokens, numbered, now)
            ?: IntentModel.command(text)?.let { listOf(catalog(it)) }
        if (steps != null) return Meaning(steps)
        val bare = f.flatMap { it.split(" ") }.filter { it !in FILLER }
        topic(bare)?.let { t -> if (bare.size <= 2 && bare.all { it in nouns(t) }) return Meaning(ask = t) }
        // Several things were asked and one is unknown: half a request is worse than none.
        val kept = strict.singleOrNull()
        if ((kept is LocalTask.Alarm || kept is LocalTask.Timer) && f.any { verb(it)?.first in setOf("goster", "bak", "soyle") }) return Meaning()
        if (kept is LocalTask.Search && ("beni" in f || "bizi" in f)) return Meaning()
        if (kept is LocalTask.Web && f.first().startsWith("internet") && web(tokens, f) == null) return Meaning()
        if (split.size > 1 && kept !is LocalTask.Search && kept !is LocalTask.Web) return Meaning()
        // The strict rules ignore words they do not know: "ses kaydini ac" is not about the volume.
        return if (strict.any { it is LocalTask.Device }) Meaning() else Meaning(strict)
    }

    private val WAY = mapOf("asagi" to "asagi", "asagiya" to "asagi", "asagilik" to "asagi", "yukari" to "yukari", "yukariya" to "yukari", "saga" to "saga", "sola" to "sola")
    /** What the voice model writes for "kaydır", which it does not know. Taken from the diary of a real user. */
    private val SLIDE = setOf("kaydir", "kaydi", "kaldir", "kalir", "aydir", "aittir")
    private val POWER = setOf("pil", "sarj", "batarya")
    /** Names without a verb that the trained model or the questions took for something else. From the same diary. */
    private val EXACT = mapOf(
        "acik uygulamalar" to LocalTask.Recents, "acilan uygulamalar" to LocalTask.Recents, "son acilan uygulamalar" to LocalTask.Recents,
        "son acik uygulamalar" to LocalTask.Recents, "acik uygulamalari goster" to LocalTask.Recents,
        "oncekine don" to device(Action.BACK), "onceki ekran" to device(Action.BACK), "onceki sayfa" to device(Action.BACK),
        "alarm kur" to LocalTask.Run("alarmlar"), "yeni alarm" to LocalTask.Run("alarmlar"), "alarm ekle" to LocalTask.Run("alarmlar"),
        "vpn" to LocalTask.Run("vpn"), "veri tasarrufu" to LocalTask.Run("veritasarrufayar"), "pil bilgileri" to LocalTask.Run("pilayar")
    )
    private val HOME = setOf("ana sayfa", "ana ekran", "anasayfa", "ana menu")

    /** Going around the screen, with nothing else in the sentence. */
    private fun moved(f: List<String>): LocalTask? {
        val w = f.dropWhile { it == "biraz" }
        if (w.joinToString(" ") in HOME) return device(Action.HOME)
        EXACT[w.joinToString(" ")]?.let { return it }
        return if (w.size == 2 && w[1] in SLIDE) WAY[w[0]]?.let { LocalTask.Scroll(it) } else null
    }

    private fun web(tokens: List<String>, f: List<String>): LocalTask? {
        val end = f.indexOfLast { it !in PARTICLE }
        val last = verb(f[end])?.first
        val what = tokens.subList(1, if (last == "ara" || last == "bak") end else tokens.size)
        // "internet faturasini odedin mi" only mentions the word.
        if (f[0] !in setOf("internette", "internetten", "internete", "interneti") && last != "ara" && last != "bak") return null
        return if (what.isEmpty() || last in setOf("dokun", "bas", "tikla", "ac", "kapat")) null else LocalTask.Web(what.joinToString(" "))
    }

    private fun rebooting(f: List<String>): Boolean {
        val w = f.filter { it !in FILLER }
        return w.size == 3 && w[0].startsWith("telefon") && w[1] == "kapatip" && verb(w[2])?.first == "ac"
    }

    /** One list of words per thing to do. A verb ends a clause, also without "ve" between them. */
    private fun split(tokens: List<String>): List<List<String>> {
        val out = mutableListOf(mutableListOf<String>())
        val f = tokens.map(CommandParser::fold)
        fun close() { if (out.last().isNotEmpty()) out += mutableListOf<String>() }
        var i = 0
        while (i < tokens.size) {
            val before = f.getOrNull(i - 1).orEmpty()
            // "on dakika sonra" is a time, not a second request.
            if (f[i] in JOIN && !(f[i] == "sonra" && UNIT.matches(before))) { close(); i++; continue }
            val v = verb(f[i])
            // Only a verb after which another verb follows can end a clause: "uyandir beni" is one.
            val more = f.drop(i + 1).any { it in JOIN || verb(it) != null }
            // "haber ver" and "kaydet bas" stay whole, and so does a verb with nothing before it.
            if (v != null && more && (out.last().isNotEmpty() || v.second)) {
                out.last() += v.first
                while (f.getOrNull(i + 1) in PARTICLE) i++
                close()
            } else out.last() += tokens[i]
            i++
        }
        return out.filter { it.isNotEmpty() }
    }

    private fun clauses(tokens: List<String>, numbered: Boolean, now: Int): List<LocalTask>? {
        val parts = split(tokens)
        val whole = one(tokens, numbered && parts.size == 1, now)
        if (parts.size < 2) return whole?.let { listOf(it) }
        // "wifi ve bluetooth'u kapat": the verb counts for both.
        val full = parts.toMutableList()
        for (i in full.lastIndex - 1 downTo 0) {
            val w = full[i].flatMap { CommandParser.fold(it).split(" ") }.filter { it !in FILLER }
            val t = topic(w)
            if (t != null && w.all { it in nouns(t) }) verbOf(full[i + 1])?.let { full[i] = full[i] + it }
        }
        val steps = full.map { one(it, false, now) }
        if (steps.none { it == null }) return steps.filterNotNull()
        return if (whole is LocalTask.Timer || whole is LocalTask.Alarm) listOf(whole) else null
    }

    private fun verbOf(tokens: List<String>) = tokens.map(CommandParser::fold).lastOrNull { verb(it) != null }?.let { verb(it)!!.first }

    private fun device(a: Action, on: Boolean = false, percent: Int = 0, app: String = "") = LocalTask.Device(Command(a, on, percent, app))

    private fun catalog(id: String): LocalTask =
        Catalog.entries.getValue(id).let { if (it.kind == 'W') LocalTask.Web(it.run) else LocalTask.Run(id) }

    /** The rules first, then the trained model, and last the rules that take any word for the name of an app. */
    private fun one(tokens: List<String>, numbered: Boolean, now: Int): LocalTask? {
        val ruled = rule(tokens, numbered, now)
        val app = (ruled as? LocalTask.Device)?.command?.takeIf { it.action == Action.OPEN_APP }
        val words = tokens.count { CommandParser.fold(it) !in FILLER }
        val loose = ruled is LocalTask.OpenApp || ruled is LocalTask.Search || ruled is LocalTask.Tap && ruled.no == null || app != null && words > 2 || app?.app == "com.android.settings"
        if (ruled != null && !loose) return ruled
        return IntentModel.command(tokens.joinToString(" "))?.let(::catalog) ?: ruled
    }

    private fun rule(tokens: List<String>, numbered: Boolean, now: Int): LocalTask? {
        val all = tokens.flatMap { CommandParser.fold(it).split(" ") }.filter { it.isNotEmpty() }
        time(all, now)?.let { return it }
        val clean = all.filter { it !in FILLER && !(it == "bir" && all.size > 2 && "onceki" !in all) }
        if (clean.isEmpty()) return null
        val v = clean.firstNotNullOfOrNull { w -> verb(w)?.first?.takeIf { w == clean.last() } } ?: clean.lastOrNull { verb(it) != null }?.let { verb(it)!!.first }
        val rest = clean.toMutableList().also { list -> list.indexOfLast { verb(it) != null }.let { if (it >= 0) list.removeAt(it) } }
        setting(rest, v)?.let { return it }
        spoken(rest, v)?.let { return it }

        val simple = (rest + listOfNotNull(v)).joinToString(" ")
        // An alarm that was not understood above must not be guessed from its numbers.
        if (all.any { it.startsWith("alarm") || it.startsWith("sayac") }) return null
        val known = LocalParser.parse(simple, numbered).singleOrNull()
        val t = topic(rest)
        // The strict rules look for one or two words and ignore the rest: "telefonu kapat dedim ona".
        if (known is LocalTask.Device) return known.takeIf {
            when (known.command.action) {
                Action.POWER_OFF -> v in OFF && rest.all { it in setOf("telefon", "telefonu", "cihaz", "cihazi") }
                Action.LOCK -> rest.all { it.startsWith("ekran") }
                // "arabanin muzigi" belongs to something else.
                Action.OPEN_APP -> rest.size <= 1 || rest.size == 2 && !Regex(".+n[iu]n").matches(rest[0])
                else -> false
            }
        }
        if (known is LocalTask.Web && all[0] !in setOf("internette", "internetten", "internete", "interneti") && all[0].startsWith("internet") && v != "ara" && v != "bak") return null
        if (known is LocalTask.OpenApp && (t != null || v !in ON)) return null
        // "beni yarin ara" asks for a call, not for a search.
        return if (known is LocalTask.Search && ("beni" in all || "bizi" in all)) null else known
    }

    private fun nouns(t: Topic): Set<String> = when (t) {
        Topic.TORCH -> setOf("el", "fener", "feneri", "fenerini", "fenerimi", "fenerin", "flas", "flasi", "isik", "isigi", "isiklar", "isiklari", "lamba", "lambayi")
        Topic.WIFI -> setOf("wifi", "wi", "fi", "yi", "ye", "i", "kablosuz", "ag", "agi", "aga", "baglanti", "baglantiyi", "baglantisini", "internet", "interneti")
        Topic.BLUETOOTH -> setOf("bluetooth", "blutut", "bluetoothu", "u", "baglantisini")
        Topic.MOBILE_DATA -> setOf("mobil", "veri", "veriyi", "verileri", "internet", "interneti", "baglantiyi")
        Topic.AIRPLANE -> setOf("ucak", "mod", "modu", "modunu", "moduna", "modundan")
        Topic.VOLUME -> setOf("ses", "sesi", "sesini", "sesin", "sesleri", "telefonu")
        Topic.BRIGHTNESS -> setOf("ekran", "ekrani", "ekranin", "parlaklik", "parlakligi", "parlakligini", "isik", "isigi", "isigini", "aydinlik", "aydinligi")
    }

    private fun topic(w: List<String>): Topic? = when {
        w.any { it.startsWith("parlakli") } -> Topic.BRIGHTNESS
        w.any { it.startsWith("ekran") } -> if (w.any { it.startsWith("isi") }) Topic.BRIGHTNESS else null
        w.any { it.startsWith("bluetooth") || it == "blutut" } -> Topic.BLUETOOTH
        "mobil" in w || "veriyi" in w -> Topic.MOBILE_DATA
        w.any { it == "wifi" || it == "kablosuz" } || "wi" in w && "fi" in w -> Topic.WIFI
        w.any { it == "ucak" } -> Topic.AIRPLANE
        w.any { it in setOf("ses", "sesi", "sesini", "sesin", "sesleri") } -> Topic.VOLUME
        w.any { it != "el" && it in nouns(Topic.TORCH) } -> Topic.TORCH
        else -> null
    }

    /** Switches, volume and brightness. [rest] is the clause without its verb and without filler. */
    private fun setting(rest: List<String>, v: String?): LocalTask? {
        val t = topic(rest) ?: return null
        val other = rest.filter { it !in nouns(t) }
        if (t != Topic.VOLUME && t != Topic.BRIGHTNESS) {
            val action = Action.valueOf(t.name)
            if (other.isEmpty()) return when {
                v in ON -> device(action, on = true)
                v in OFF -> device(action)
                t == Topic.AIRPLANE && v in setOf("al", "gec", "gir") -> device(action, on = true)
                t == Topic.AIRPLANE && v == "cik" -> device(action)
                else -> null
            }
            if (other == listOf("devreye") && v in setOf("sok", "al")) return device(action, on = true)
            return if (other == listOf("devre", "disi") && v in setOf("birak", "yap")) device(action) else null
        }
        val loud = t == Topic.VOLUME
        val set = if (loud) Action.VOLUME_SET else Action.BRIGHTNESS_SET
        val up = if (loud) Action.VOLUME_UP else Action.BRIGHTNESS_UP
        val down = if (loud) Action.VOLUME_DOWN else Action.BRIGHTNESS_DOWN
        val left = other.filter { it !in MUCH && it != "yuzde" && it != "kadar" }
        if (left.isEmpty() && "yuzde" !in other) {
            if (loud && v in OFF) return device(Action.MUTE)
            if (v in UP) return device(up)
            if (v in DOWN) return device(down)
            return null
        }
        if (left.all { it == "yari" || it == "yariya" || it == "yarisina" }) return if (v in SET + DOWN) device(set, percent = 50) else null
        if (left.all { it in TOP }) return when {
            v in OFF -> if (loud) device(Action.MUTE) else null
            v in DOWN -> device(set, percent = 10)
            v in UP + SET -> device(set, percent = 100)
            else -> null
        }
        if (left.size == 2 && left[0] == "en") {
            if (left[1].startsWith("yuksek") || left[1] == "yukari" || left[1] == "yukariya") return device(set, percent = 100)
            if (left[1].startsWith("dusuk") || left[1].startsWith("dusug") || left[1] == "aza" || left[1].startsWith("kisi")) return device(set, percent = 10)
        }
        (if (left.size == 1 && left[0] in setOf("yuz", "yuze")) 100 else LocalParser.number(left))?.let { n -> return if (n in 0..100 && v in SET) device(set, percent = n) else null }
        // "ses cok yuksek" is a complaint about it, "sesi yuksek yap" a wish.
        if (left.size == 1 && loud) {
            val high = left[0] in setOf("yuksek", "gurultulu")
            val low = left[0] in setOf("az", "kisik", "dusuk", "alcak", "duyulmuyor", "duyamiyorum", "duymuyorum", "cikmiyor", "gelmiyor")
            if (v == "yap") return if (high) device(up) else if (low) device(down) else null
            if (v == null) return if (high) device(down) else if (low) device(up) else null
        }
        return null
    }

    /** Whole expressions that name a situation or a question. All words have to belong to it. */
    private fun spoken(rest: List<String>, v: String?): LocalTask? {
        fun only(vararg words: String) = rest.all { it in words || it in MUCH }
        fun has(vararg words: String) = rest.any { it in words }
        val screen = rest.any { it.startsWith("ekran") }
        val blind = has("goremiyorum", "gormuyorum", "gorunmuyor", "gorunmuyo")
        if (screen) {
            val s = arrayOf("ekran", "ekrani", "ekranin", "ekrandaki")
            if (v == "aydinlat" && only(*s)) return device(Action.BRIGHTNESS_UP)
            if (v == "karart" && only(*s)) return device(Action.BRIGHTNESS_DOWN)
            if (v == null && (has("karanlik", "los", "sonuk") || blind) && only(*s, "karanlik", "los", "sonuk", "goremiyorum", "gormuyorum", "gorunmuyor", "yaziyi", "yazilari"))
                return device(Action.BRIGHTNESS_UP)
            if (v == null && has("parlak", "aydinlik") && only(*s, "parlak", "aydinlik")) return device(Action.BRIGHTNESS_DOWN)
            if (v == null && has("gozumu", "gozlerimi") && only(*s, "gozumu", "gozlerimi", "aliyor", "yoruyor", "yakiyor", "agritiyor", "acitiyor"))
                return device(Action.BRIGHTNESS_DOWN)
            if (v == "cek" && only(*s, "goruntusu", "goruntusunu", "fotografini", "resmini")) return device(Action.SCREENSHOT)
            if (v == "al" && has("goruntusu", "goruntusunu", "resmi", "resmini") && only(*s, "goruntusu", "goruntusunu", "resmi", "resmini")) return device(Action.SCREENSHOT)
        }
        if (v == null && has("karanlik") && has("burasi", "burda", "burada", "ortalik", "etraf", "oda") &&
            only("karanlik", "burasi", "burda", "burada", "ortalik", "etraf", "oda")) return device(Action.TORCH, on = true)
        if (v == null && blind && has("onumu", "sey", "hicbir") && only("onumu", "sey", "hicbir", "goremiyorum", "gormuyorum", "karanlikta", "karanlik", "burada", "burda"))
            return device(Action.TORCH, on = true)
        if (v == null && has("duyamiyorum", "duymuyorum", "duyulmuyor", "duyulmuyorsun") &&
            only("duyamiyorum", "duymuyorum", "duyulmuyor", "duyulmuyorsun", "seni", "sesini", "sesin", "ne", "dedigini")) return device(Action.VOLUME_UP)
        if (v == null && has("bagiriyorsun") && only("bagiriyorsun")) return device(Action.VOLUME_DOWN)
        if (rest.any { it == "sessiz" || it == "sessize" } && v in setOf("al", "gec", "yap") && only("sessiz", "sessize", "telefon", "telefonu", "moda", "mod"))
            return device(Action.MUTE)

        if ((v == null || v == "soyle" || v == "goster") && rest.any { it.startsWith("sarj") || it in setOf("pil", "pilim", "pilin", "pili") } &&
            rest.all { it.startsWith("sarj") || it in MUCH || it in setOf("pil", "pilim", "pilin", "pili", "ne", "kadar", "kac", "kaldi", "kalmis", "var",
                "yuzde", "yuzdesi", "durumu", "durumunu", "durumda", "nedir", "nasil", "bitiyor", "bitti", "az") }) {
            if (rest.size > 1 || v != null) return device(Action.BATTERY)
        }
        if ((has("kac", "kaca") || v == "soyle") && has("saat", "saati", "saatin") && only("saat", "saati", "saatin", "kac", "kaca", "geldi", "an", "oldugunu", "olmus", "ne"))
            return device(Action.TIME)
        if (v == "kilitle" && rest.isNotEmpty() && only("ekran", "ekrani", "telefon", "telefonu")) return device(Action.LOCK)
        if (v in setOf("don", "git", "gec", "gel", "al") && has("ana") && only("ana", "geri", "ekran", "ekrana", "sayfa", "sayfaya", "menuye")) return device(Action.HOME)
        if (v in setOf("don", "git", "gec", "gel") && has("geri", "onceki") && only("geri", "bir", "onceki", "sayfaya", "ekrana", "sayfa")) return device(Action.BACK)
        if (rest.size in 2..3 && "son" in rest && rest.any { it.startsWith("uygulama") } && only("en", "son", "uygulama", "uygulamalar", "uygulamalari", "uygulamalara"))
            return LocalTask.Recents
        if (has("fotograf", "resim", "foto") && (v == "cek" && only("fotograf", "resim", "foto") ||
                v == null && has("cekmek", "cekelim", "cekecegim") && only("fotograf", "resim", "foto", "cekmek", "istiyorum", "cekelim", "cekecegim")))
            return device(Action.OPEN_APP, app = "org.lineageos.aperture")

        if (rest == listOf("geri") && v == null) return device(Action.BACK)
        if (rest == listOf("internete") && v == "baglan") return device(Action.WIFI, on = true)
        if (v == "cal" && rest.isNotEmpty() && only("muzik", "muzigi", "sarki", "bir")) return device(Action.OPEN_APP, app = "org.lineageos.twelve")
        if (v == "baslat" && "yeniden" in rest && only("yeniden", "telefon", "telefonu", "cihazi")) return device(Action.REBOOT)

        // Going into an app: "ayarlara gir", "takvime bak".
        if (rest.size in 1..2 && v in setOf("gir", "gec", "git", "goster", "bak", "baslat", "calistir")) {
            val opened = LocalParser.parse((rest + "ac").joinToString(" ")).singleOrNull()
            if (opened is LocalTask.Device && opened.command.action == Action.OPEN_APP) return opened
            if (opened is LocalTask.OpenApp && v != "bak" && v != "goster" && v != "gec" && v != "git") return opened
        }
        return null
    }

    /** "kapat" after the torch went on, "biraz daha" after the volume changed. */
    private fun followUp(f: List<String>, before: Before): Command? {
        val last = before.last ?: return null
        val w = f.filter { it !in PARTICLE && it !in setOf("biraz", "azicik", "bir", "da", "de", "bi") }
        val step = mapOf(Action.VOLUME_UP to Action.VOLUME_DOWN, Action.VOLUME_DOWN to Action.VOLUME_UP,
            Action.BRIGHTNESS_UP to Action.BRIGHTNESS_DOWN, Action.BRIGHTNESS_DOWN to Action.BRIGHTNESS_UP)
        val switch = last.action in setOf(Action.TORCH, Action.WIFI, Action.BLUETOOTH, Action.MOBILE_DATA, Action.AIRPLANE)
        val undo = w == listOf("geri", "al") || w == listOf("eski", "haline", "getir")
        if (switch) return when {
            undo || w == listOf("geri", "kapat") && last.on || w == listOf("geri", "ac") && !last.on -> last.copy(on = !last.on)
            w.size == 1 && verb(w[0])?.first in OFF -> last.copy(on = false)
            w.size == 1 && verb(w[0])?.first in ON -> last.copy(on = true)
            else -> null
        }
        val other = step[last.action] ?: return null
        val upward = last.action == Action.VOLUME_UP || last.action == Action.BRIGHTNESS_UP
        val rest = w.filter { it != "daha" }
        return when {
            undo || rest == listOf("fazla", "oldu") || rest == listOf("cok", "oldu") -> Command(other)
            w == listOf("daha") || w == listOf("tekrar") || w == listOf("yine") || w == listOf("yetmedi") -> last
            rest.size == 1 && verb(rest[0])?.first in UP -> Command(if (upward) last.action else other)
            rest.size == 1 && verb(rest[0])?.first in DOWN -> Command(if (upward) other else last.action)
            else -> null
        }
    }

    private val CLOCK_NOUN = listOf("alarm", "sayac", "zamanlayici")

    private val WAKE = Regex("uyan(acagim|acagimi|mak|mam|maliyim|ayim)")
    private val RISE = Regex("kalk(acagim|acagimi|mak|mam|maliyim|ayim)")
    private val NEED = setOf("lazim", "gerekiyor", "sart", "istiyorum", "hatirla", "unutma", "gerekli")

    /** "Yarın sabah altıda uyanacağım": said to us, that is a wish. "Uyanmam" alone is a no. */
    private fun rising(all: List<String>): Boolean {
        val word = all.firstOrNull { WAKE.matches(it) || RISE.matches(it) } ?: return false
        if ((word.endsWith("mam") || word.endsWith("mak")) && all.none { it in NEED }) return false
        return WAKE.matches(word) || all.any { it == "yarin" || it.startsWith("sabah") || it == "hatirla" }
    }

    /** Alarms and timers. Every number has to have a meaning, or nothing is set. */
    private fun time(all: List<String>, now: Int): LocalTask? {
        val verbs = all.mapNotNull { verb(it)?.first }
        val noun = all.any { w -> CLOCK_NOUN.any(w::startsWith) }
        val wish = "uyandir" in verbs || "kaldir" in verbs || "hatirlat" in verbs || "haber" in all && "ver" in verbs || "tut" in verbs
        // "alarm larimi goster" is a wish to see them.
        if (verbs.any { it in setOf("goster", "bak", "soyle") }) return null
        val rise = rising(all)
        if (!noun && !wish && !rise || all.any { it in OFF || it.startsWith("sil") || it.startsWith("iptal") }) return null
        val w = all.filter { it !in FILLER && verb(it) == null && it != "haber" && CLOCK_NOUN.none(it::startsWith) && it != "sure" && it != "icin" && !(rise && (it in NEED || WAKE.matches(it) || RISE.matches(it))) }
        if (w.any { UNIT.matches(it) } && w.first() != "saat") return duration(w.filter { it != "sonra" && it != "sonraya" })
        return if ("tut" in verbs) null else clock(w.filter { it != "saat" }, now)
    }

    private fun duration(w: List<String>): LocalTask? {
        var total = 0
        var number = mutableListOf<String>()
        for (word in w) {
            if (!UNIT.matches(word)) { number += word; continue }
            val unit = if (word.startsWith("saat")) 3600 else if (word.startsWith("dak")) 60 else 1
            val half = number.lastOrNull()?.startsWith("bucu") == true
            val n = LocalParser.number(if (half) number.dropLast(1) else number)
            total += when {
                number == listOf("yarim") -> unit / 2
                number == listOf("ceyrek") && unit == 3600 -> 900
                n != null && n > 0 -> n * unit + if (half) unit / 2 else 0
                else -> return null
            }
            number = mutableListOf()
        }
        return if (number.isEmpty() && total in 1..86400) LocalTask.Timer(total) else null
    }

    /** Until then somebody who is still up calls the coming morning "yarın". */
    private const val LATE = 4 * 60

    private fun clock(words: List<String>, now: Int): LocalTask? {
        val part = setOf("sabah", "sabahleyin", "aksam", "ogle", "ogleden", "ogleyin")
        val tomorrow = "yarin" in words
        var w = words.filter { it != "yarin" }
        // "gece" is both "night" and the folded "geçe", which stands last and after a number.
        val past = w.size >= 3 && w.last() == "gece"
        val until = w.size >= 3 && w.last() == "kala"
        if (past || until) w = w.dropLast(1)
        val night = "gece" in w
        val evening = "aksam" in w
        val noon = w.any { it.startsWith("ogle") }
        val sonra = "ogleden" in w && "sonra" in w
        w = w.filter { it !in part && it != "gece" && !(sonra && it == "sonra") }
        if (w.isEmpty()) return null
        var hour: Int
        var minute: Int
        if (past || until) {
            val quarter = w.last() == "ceyrek"
            // "sekizi on" is 8 and 10. The first word that has a case ending finishes the hour.
            val cut = if (quarter) w.lastIndex else (1 until w.size).firstOrNull { w[it - 1].last() in "aeiu" && w[it - 1] !in setOf("iki", "alti", "yedi", "yirmi", "elli") } ?: return null
            hour = LocalParser.number(w.take(cut)) ?: return null
            val m = if (quarter) 15 else LocalParser.number(w.drop(cut)) ?: return null
            if (hour !in 0..23 || m !in 1..59) return null
            minute = if (past) m else 60 - m
            if (until) hour = if (hour == 0) 23 else if (hour == 1 && !night) 12 else hour - 1
        } else {
            val half = w.last().startsWith("bucu")
            val n = LocalParser.numbers(w)
            if (w.dropLast(if (half) 1 else 0).any { LocalParser.number(listOf(it)) == null }) return null
            if (n.size !in 1..2 || half && n.size == 2) return null
            hour = n[0]
            minute = if (half) 30 else n.getOrElse(1) { 0 }
        }
        when {
            evening && hour in 4..11 || night && hour in 8..11 || noon && hour in 1..6 -> hour += 12
            night && hour == 12 -> hour = 0
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        // The clock app rings at the next such time. Later today would be a day too early.
        // After midnight "yarın sabah" is the morning that comes next.
        if (tomorrow && hour * 60 + minute > now && !(now < LATE && "sabah" in words)) return null
        return LocalTask.Alarm(hour, minute)
    }
}
