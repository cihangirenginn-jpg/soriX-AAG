package com.nxg.openclawproot.assistant

import java.util.Calendar

/** How it came to do something. Kept with every command, so that "neden yaptın" gets the real reason and not a guess. */
enum class Why(val id: String) {
    /** Nobody wrote it down, as in the diaries of older versions. */
    UNKNOWN(""),
    RULE("kural"), LESSON("ders"), SAME("ayni"), YES("evet"), SOUND("ses"), SCREEN("ekran"), PLACE("ayar"), HABIT("aliskanlik"),
    /** We only asked, or the user said no. */
    ASKED("soru"), DENIED("hayir");

    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } ?: UNKNOWN }
}

/** [means] is the command that was chosen, [from] the lesson it was taken from. */
class Because(val why: Why = Why.RULE, val means: String = "", val from: String = "")

/**
 * Answers questions about what was done, from the diary: "neden yaptın", "neyi anlamadın", "dün ne
 * yaptın". Every word of the question has to be known, or it is about something else.
 */
class Diary(private val events: List<Brain.Event>, private val lessons: List<Brain.Lesson>, private val now: Long, private val full: Boolean) {
    enum class Kind { WHY, WHY_NOT, WHY_ASK, LOST, DONE, LAST, LEARNED }
    private enum class Part { ALL, MORNING, EVENING, NIGHT }
    /** [days] ago, or the last seven days when it is [WEEK]. [about] is what "feneri neden açtın" names. */
    private class Asked(val kind: Kind, val days: Int?, val part: Part, val about: List<String>)

    companion object {
        private const val WEEK = -7
        private const val DAY = 86_400_000L
        private const val MANY = 3
        private val WHY = setOf("neden", "niye", "nicin")
        private val WHAT = setOf("ne", "neler", "neleri", "neyi", "nesini", "hangi", "kac", "nelerini")
        private val SMALL = setOf("bana", "acaba", "peki", "sen", "lutfen", "soyle", "ya", "ki", "tam", "olarak", "toplam", "is", "isi", "isleri", "soz", "sozu", "sozleri", "sozlerimi", "sozumu",
            "bunu", "onu", "oyle", "boyle", "bu", "o", "benden", "simdiye", "kadar", "beni", "dedigimi", "dediklerimi", "sey", "seyi", "seyleri")
        private val LAST = setOf("en", "son", "az", "once", "demin", "deminki", "sonuncu")
        private val TIME = setOf("bugun", "dun", "evvelsi", "gun", "hafta", "sabah", "aksam", "gece", "onceki")
        /** "Yaptın", "açmadın", "kapattın": you did, you did not. */
        private val YOU = Regex(".{1,}[dt][iu]n(iz)?")
        private val YOU_NOT = Regex(".+m[ae]d[iu]n(iz)?")
        private val LOST = setOf("anlamadin", "anlayamadin", "bilemedin", "yapamadin", "yapmadin", "taniyamadin", "tanimadin", "cozemedin")
        private val FIXED = mapOf("son yaptigin is ne" to Kind.LAST, "nereden anladin" to Kind.WHY, "nasil anladin" to Kind.WHY, "bunu nereden anladin" to Kind.WHY, "bunu nasil anladin" to Kind.WHY,
            "neden" to Kind.WHY, "niye" to Kind.WHY)

        /** What is different after a command, from the same list the language model compares with. */
        private val results: List<Pair<List<LocalTask>, String>> by lazy {
            Diary::class.java.getResourceAsStream("/anlama/sonuclar.txt")?.bufferedReader()?.use { r -> r.readLines() }.orEmpty().map { it.split("|") }.filter { it.size == 3 }.map { Brain.steps(it[1]) to it[2].trim() }
        }

        fun result(means: String): String? = Brain.steps(means).takeIf { it.isNotEmpty() }?.let { steps -> results.firstOrNull { it.first == steps }?.second }

        private fun read(question: String): Asked? {
            val said = CommandParser.fold(question).split(" ").filter { it.isNotEmpty() }
            FIXED[said.joinToString(" ")]?.let { return Asked(it, null, Part.ALL, emptyList()) }
            val verb = said.lastOrNull { YOU.matches(it) } ?: return null
            // "En son" and "az önce" are one thing, "önceki gün" is another.
            val recent = "demin" in said || "deminki" in said || "sonuncu" in said || "son" in said || "az" in said && "once" in said
            val rest = said.filter { it != verb && it !in SMALL && it !in TIME && it !in LAST && it !in WHY && it !in WHAT }
            val days = when {
                "bugun" in said || "bu" in said && ("sabah" in said || "aksam" in said || "gece" in said) -> 0
                "evvelsi" in said || "onceki" in said && "gun" in said -> 2
                "dun" in said -> 1
                "hafta" in said -> WEEK
                else -> null
            }
            val part = if ("sabah" in said) Part.MORNING else if ("aksam" in said) Part.EVENING else if ("gece" in said) Part.NIGHT else Part.ALL
            val not = YOU_NOT.matches(verb)
            if (said.any { it in WHY }) {
                val kind = if (verb == "sordun") Kind.WHY_ASK else if (not) Kind.WHY_NOT else Kind.WHY
                val stem = verb.takeUnless { it.startsWith("yap") || it == "sordun" || it in LOST }
                return Asked(kind, days, part, rest + listOfNotNull(stem))
            }
            if (said.none { it in WHAT } || rest.isNotEmpty()) return null
            return when {
                verb in LOST -> Asked(Kind.LOST, days, part, emptyList())
                verb == "ogrendin" -> Asked(Kind.LEARNED, days, part, emptyList())
                verb != "yaptin" -> null
                recent && days == null -> Asked(Kind.LAST, null, part, emptyList())
                else -> Asked(Kind.DONE, days ?: 0, part, emptyList())
            }
        }

        fun kind(question: String): Kind? = read(question)?.kind

        /** Surely about us, also when nobody said our name. "Neden geldin" may be meant for somebody in the room. */
        fun plain(question: String) = " " in question.trim() && read(question)?.about?.isEmpty() == true
    }

    private fun midnight(daysAgo: Int) = Calendar.getInstance().run {
        timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.DAY_OF_YEAR, -daysAgo); timeInMillis
    }

    private fun span(a: Asked): LongRange = when {
        a.days == null -> 0L..Long.MAX_VALUE
        a.days == WEEK -> midnight(6)..now
        else -> midnight(a.days).let { from ->
            val hour = DAY / 24
            when (a.part) {
                Part.ALL -> from until midnight(a.days - 1)
                Part.MORNING -> from + 4 * hour until from + 12 * hour
                Part.EVENING -> from + 17 * hour until from + 24 * hour
                Part.NIGHT -> from + 21 * hour until from + 29 * hour
            }
        }
    }

    private fun name(a: Asked): String {
        val part = when (a.part) { Part.ALL -> ""; Part.MORNING -> " sabah"; Part.EVENING -> " akşam"; Part.NIGHT -> " gece" }
        return when (a.days) { 0 -> if (part.isEmpty()) "Bugün" else "Bu$part"; 1 -> "Dün$part"; 2 -> "Önceki gün$part"; WEEK -> "Son yedi günde"; else -> "" }
    }

    private fun time(at: Long): String = Calendar.getInstance().run {
        timeInMillis = at
        val clock = "%02d.%02d".format(get(Calendar.HOUR_OF_DAY), get(Calendar.MINUTE))
        if (at >= midnight(0)) "Saat $clock" else if (at >= midnight(1)) "Dün $clock" else "%d.%d günü %s".format(get(Calendar.DAY_OF_MONTH), get(Calendar.MONTH) + 1, clock)
    }

    /** One word is mostly a word that was lost on the way, and says nothing about a wish. */
    private fun lost(e: Brain.Event) = e.work && !e.ok && " " in e.said && !e.said.startsWith("(") && (e.reply == AssistantEngine.NOT_UNDERSTOOD || e.reply == AssistantEngine.NOTHING_TO_DO)

    /** What "neyi anlamadın" ends with, so the next command can be the answer to it. */
    fun puzzle(question: String): String? = read(question)?.takeIf { it.kind == Kind.LOST }?.let { a -> puzzles(a).firstOrNull()?.said }

    /** Only what is still not known. The newest first. */
    private fun puzzles(a: Asked): List<Brain.Event> = span(a).let { s ->
        events.asReversed().filter { it.at in s && lost(it) }.distinctBy { CommandParser.fold(it.said) }.filter { e -> lessons.none { Kin.same(it.said, e.said) } && !Brain.known(e.said) }
    }

    fun answer(question: String): String? {
        val a = read(question) ?: return null
        val s = span(a)
        val here = events.filter { it.at in s }
        return when (a.kind) {
            Kind.LAST -> here.lastOrNull { it.ok && it.work }?.let { "${time(it.at)}, \"${it.said}\" dedin. ${it.reply}" } ?: "Henüz bir şey yapmadım"
            Kind.DONE -> done(a, here.filter { it.work })
            Kind.LOST -> puzzles(a).let { all ->
                if (all.isEmpty()) (if (a.days == null) "Anlamadığım" else "${name(a)} anlamadığım") + " bir söz kalmadı"
                else "Şunları anlamadım: ${all.take(MANY).joinToString(", ") { "\"${it.said}\"" }}${if (all.size > MANY) " ve ${all.size - MANY} söz daha" else ""}. \"${all[0].said}\" derken ne istemiştin?"
            }
            Kind.LEARNED -> learned(a, s)
            Kind.WHY -> find(a, here.filter { it.ok && it.work })?.let(::why) ?: if (a.about.isEmpty()) "Henüz bir şey yapmadım" else "Günlüğümde öyle bir iş bulamadım"
            Kind.WHY_NOT -> find(a, here.filter { it.work && !it.ok && " " in it.said || it.why == Why.DENIED })?.let(::whyNot) ?: "Günlüğümde yapamadığım öyle bir iş yok"
            Kind.WHY_ASK -> here.lastOrNull { it.why == Why.ASKED }?.let { "\"${it.said}\" sözünü tanımıyordum. Yanlış bir iş yapmamak için sordum" + (if (it.means.isEmpty()) "" else ", çünkü aklıma \"${it.means}\" geldi") } ?: "Son zamanlarda bir şey sormadım"
        }
    }

    /** Without a name it is about the last one. */
    private fun find(a: Asked, all: List<Brain.Event>): Brain.Event? = all.lastOrNull { e ->
        val words = CommandParser.fold("${e.said} ${e.means} ${e.reply}").split(" ")
        a.about.all { q -> words.any { Kin.word(q, it) } }
    }

    private fun why(e: Brain.Event): String {
        val start = "${time(e.at)}, \"${e.said}\" dedin. "
        val end = e.reply
        val hope = result(e.means)?.let { ". Beklediğim sonuç: $it" }.orEmpty()
        return when (e.why) {
            Why.RULE -> start + "Bu bildiğim bir komut. $end"
            Why.LESSON -> start + "Bunu bana sen öğrettin: ${e.means}$hope"
            Why.SAME -> start + "Öğrettiğin \"${e.from}\" sözüyle aynı şey olduğunu düşündüm: ${e.means}$hope"
            Why.YES -> start + "Emin değildim, \"${e.means}\" mı diye sordum, sen de onayladın$hope"
            Why.SOUND -> start + "Tam duyamadım, sesi en çok \"${e.means}\" sözüne benziyordu"
            Why.SCREEN -> start + "Ekranda \"${e.means}\" yazıyordu, ona dokundum"
            Why.PLACE -> start + "Telefonun ayarlarında bu adla bir yer buldum. $end"
            Why.HABIT -> "${time(e.at)}, ${e.said}. Defterde bu alışkanlığı onaylayıp kendiliğimden yapmamı istemiştin"
            else -> start + "$end. Nedenini o zaman not etmemiştim"
        }
    }

    private fun whyNot(e: Brain.Event): String = when {
        e.why == Why.DENIED -> "\"${e.said}\" mı diye sordum, sen hayır dedin"
        lost(e) && e.reply == AssistantEngine.NOTHING_TO_DO -> "\"${e.said}\" sözünü duydum ama içinde yapabileceğim bir iş bulamadım. Öğretmek istersen \"${e.said} deyince\" diye başla"
        lost(e) -> "\"${e.said}\" sözünü bildiğim hiçbir işe bağlayamadım. Öğretmek istersen \"${e.said} deyince\" diye başla"
        else -> "\"${e.said}\" dedin ama olmadı: ${e.reply}"
    }

    private fun done(a: Asked, all: List<Brain.Event>): String {
        val oldest = events.firstOrNull()?.at ?: now
        if (all.isEmpty()) return if (a.days == 0) "${name(a)} henüz bir şey yapmadım" else if (oldest > span(a).last) "${name(a)} için kaydım yok" else "${name(a)} bir şey yapmadım"
        val good = all.filter { it.ok }
        val least = if (full && oldest >= span(a).first) "en az " else ""
        val named = good.filter { !it.said.startsWith("(") }
        val often = named.groupBy { CommandParser.fold(it.said) }.values.filter { it.size >= MANY }.sortedByDescending { it.size }.take(MANY)
        return "${name(a)} $least${good.size} iş yaptım, ${all.size - good.size} sözü yapamadım" +
            (if (often.isEmpty()) "" else ". En çok: " + often.joinToString(", ") { "${it.last().said} ${it.size} kez" }) +
            (if (named.isEmpty()) "" else ". Son işler: " + named.takeLast(MANY).joinToString(", ") { it.said })
    }

    private fun learned(a: Asked, s: LongRange): String {
        val all = if (a.days == null) lessons else lessons.filter { it.at in s }
        if (all.isEmpty()) return if (a.days == null) "Henüz senden bir söz öğrenmedim" else "${name(a)} yeni bir söz öğrenmedim"
        return (if (a.days == null) "" else "${name(a)} ") + "${all.size} söz öğrendim. " + all.takeLast(MANY).joinToString(", ") { "\"${it.said}\" deyince ${it.means.removePrefix("ayar: ")}" }
    }
}
