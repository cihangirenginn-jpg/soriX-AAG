package com.nxg.openclawproot.assistant

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Calendar
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * What the assistant has learned from its user, and a diary of what it did. Everything is answered
 * from memory, so a command never waits for the disk. Both files only grow at the end: a dead
 * battery can cost the last line, never the rest. They stay in the private folder of the app.
 */
class Brain(private val folder: File, private val disk: Executor = Executors.newSingleThreadExecutor(), private val clock: () -> Long = System::currentTimeMillis) {
    companion object {
        const val MAX_LESSONS = 500
        private const val MAX_LENGTH = 120
        private const val MAX_DIARY = 1_000_000L
        private const val SHOWN_EVENTS = 200
        /** Alike enough to ask about, never enough to act on. */
        private const val NEAR = 0.8
        private const val AHEAD = 0.05
        /** So often denied that we ask before doing it again. */
        private const val DOUBT = 2
        private val WRONG = setOf("yanlis", "yanlis anladin", "yanlis yaptin", "onu demedim", "bunu demedim", "oyle demedim", "onu istemedim", "bunu istemedim", "yanlis oldu", "yanlis duydun")
        /** Words that answer us. As lessons they would hijack every later answer. */
        private val ANSWERS = setOf("evet", "hayir", "tamam", "yok", "olur", "iptal", "dur", "asistan", "degil", "aynen", "he")
        private val teaching = Regex("^(.+?)\\s+(deyince|dedi[ğg]imde|dedi[ğg]im zaman|dersem)\\s+(.+)$", RegexOption.IGNORE_CASE)

        fun denies(text: String) = CommandParser.fold(text) in WRONG

        /** "Yolumu göremiyorum deyince feneri aç": what is said, and what it shall mean. */
        fun lesson(text: String): Pair<String, String>? =
            teaching.find(text.trim())?.let { it.groupValues[1].trim() to it.groupValues[3].trim() }

        /** The steps of a lesson. Only what is harmless when it was misheard may be learned. */
        fun steps(means: String): List<LocalTask> = Understanding.of(means).steps.takeIf(FollowUp::allows).orEmpty()

        /** The rules know this sentence. It was then misheard, not misunderstood, and must keep its meaning. */
        fun known(said: String) = Understanding.refuses(said) || Understanding.of(said).steps.isNotEmpty()

        private fun key(text: String) = CommandParser.fold(text).trim()
    }

    class Lesson(val said: String, val means: String)
    class Event(val at: Long, val said: String, val reply: String, val ok: Boolean, val work: Boolean = true)

    private val lessonFile = File(folder, "dersler.jsonl")
    private val diaryFile = File(folder, "gunluk.jsonl")
    private val lessons = LinkedHashMap<String, Lesson>()
    /** What a sentence does not mean. */
    private val refused = HashSet<Pair<String, String>>()
    private val doubts = HashMap<String, Int>()
    private val events = ArrayDeque<Event>()
    private var lines = 0

    init {
        folder.mkdirs()
        read(lessonFile) { apply(it.getString("ne"), it.getString("soz"), it.optString("anlam")); lines++ }
        read(diaryFile) { event(Event(it.getLong("an"), it.getString("soz"), it.getString("cevap"), it.getBoolean("oldu"), it.optBoolean("is", true))) }
        if (lines > 200 + 4 * (lessons.size + refused.size + doubts.size)) compact()
    }

    @Synchronized fun all(): List<Lesson> = lessons.values.toList()

    /** The learned meaning of exactly this sentence. */
    @Synchronized fun recall(said: String): Lesson? = lessons[key(said)]

    /** A learned sentence that sounds almost like this one. The caller has to ask. */
    @Synchronized
    fun near(said: String): Lesson? {
        if (lessons.isEmpty() || Understanding.refuses(said)) return null
        val best = lessons.values.map { it to SecondPass.alike(it.said, said) }.filter { it.second >= NEAR && !isRefused(said, it.first.means) }.sortedByDescending { it.second }
        val first = best.firstOrNull() ?: return null
        val other = best.firstOrNull { key(it.first.means) != key(first.first.means) }
        return first.first.takeIf { other == null || first.second - other.second >= AHEAD }
    }

    @Synchronized fun isRefused(said: String, means: String) = (key(said) to key(means)) in refused

    /** The user has denied this more than once, so something about it goes wrong. */
    @Synchronized fun doubtful(said: String) = (doubts[key(said)] ?: 0) >= DOUBT

    /** Why it cannot be learned, or null when it has been. */
    @Synchronized
    fun teach(said: String, means: String): String? {
        val k = key(said)
        return when {
            k in ANSWERS || k.length < 3 -> "Bu söz çok kısa, öğrenemem"
            said.length > MAX_LENGTH || means.length > MAX_LENGTH -> "Bu söz çok uzun, öğrenemem"
            Memory.secret(said) || Memory.secret(means) -> "Şifre ve numara gibi bilgileri öğrenmem"
            known(said) -> "Bu sözün zaten bir işi var"
            steps(means).isEmpty() -> "Yapmam gereken işi anlamadım, öğrenemedim"
            k !in lessons && lessons.size >= MAX_LESSONS -> "Yerim doldu, önce eski bir söz silinmeli"
            else -> { change("ogren", said.trim(), means.trim()); null }
        }
    }

    /** [means] is null when the rules, not a lesson or a question, had chosen what to do. */
    @Synchronized
    fun wrong(said: String, means: String?) = if (means == null) change("suphe", said, "") else change("yanlis", said, means)

    /** "Evet": the doubt about a sentence is over. */
    @Synchronized fun right(said: String) { if (key(said) in doubts) change("dogru", said, "") }

    @Synchronized
    fun forget(said: String): Boolean = (key(said) in lessons).also { if (it) change("unut", said, "") }

    /** Writes down what was done, or with [work] false only said. Secrets are left out, the rest never leaves the phone. */
    @Synchronized
    fun record(said: String, reply: String, ok: Boolean, work: Boolean = true) {
        fun clean(s: String) = if (Memory.secret(s)) "(gizli)" else s.take(300)
        val e = Event(clock(), clean(said), clean(reply), ok, work)
        event(e)
        val line = JSONObject().put("an", e.at).put("soz", e.said).put("cevap", e.reply).put("oldu", e.ok).put("is", e.work).toString()
        disk.execute {
            if (diaryFile.length() > MAX_DIARY) diaryFile.renameTo(File(folder, "gunluk-eski.jsonl").also { it.delete() })
            append(diaryFile, line)
        }
    }

    /** Looks into its own notes: "en son ne yaptın", "bugün ne yaptın", "ne öğrendin". */
    @Synchronized
    fun answer(question: String): String? = when (key(question)) {
        "en son ne yaptin", "az once ne yaptin", "son yaptigin is ne", "demin ne yaptin" ->
            events.lastOrNull { it.ok && it.work }?.let { "Saat ${time(it.at)}, \"${it.said}\" dedin. ${it.reply}" } ?: "Henüz bir şey yapmadım"
        "bugun ne yaptin", "bugun neler yaptin", "bugun kac is yaptin" -> {
            val now = day(clock())
            val today = events.filter { it.work && day(it.at) == now }
            val done = today.count { it.ok }
            if (today.isEmpty()) "Bugün henüz bir şey yapmadım"
            else "Bugün ${if (today.size == SHOWN_EVENTS) "en az " else ""}$done iş yaptım, ${today.size - done} sözü yapamadım. Son işler: " + today.filter { it.ok }.takeLast(3).joinToString(", ") { it.said }
        }
        "ne ogrendin", "neler ogrendin", "benden ne ogrendin" ->
            if (lessons.isEmpty()) "Henüz senden bir söz öğrenmedim"
            else "${lessons.size} söz öğrendim. " + lessons.values.toList().takeLast(3).joinToString(", ") { "\"${it.said}\" deyince ${it.means}" }
        else -> null
    }

    private fun day(at: Long) = Calendar.getInstance().run { timeInMillis = at; get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }

    private fun time(at: Long) = Calendar.getInstance().run { timeInMillis = at; "%02d.%02d".format(get(Calendar.HOUR_OF_DAY), get(Calendar.MINUTE)) }

    private fun event(e: Event) { events.addLast(e); if (events.size > SHOWN_EVENTS) events.removeFirst() }

    private fun change(what: String, said: String, means: String) {
        apply(what, said, means)
        val line = line(what, said, means)
        disk.execute { append(lessonFile, line) }
    }

    private fun apply(what: String, said: String, means: String) {
        val k = key(said)
        when (what) {
            "ogren" -> { lessons.remove(k); lessons[k] = Lesson(said, means); refused.remove(k to key(means)); doubts.remove(k) }
            "yanlis" -> { if (key(lessons[k]?.means ?: "") == key(means)) lessons.remove(k); refused.add(k to key(means)) }
            "suphe" -> doubts[k] = (doubts[k] ?: 0) + 1
            "dogru" -> doubts.remove(k)
            "unut" -> lessons.remove(k)
        }
    }

    private fun line(what: String, said: String, means: String) = JSONObject().put("ne", what).put("soz", said).put("anlam", means).toString()

    /** One broken line must not cost the others. */
    private fun read(file: File, use: (JSONObject) -> Unit) {
        try {
            if (file.exists()) file.forEachLine { if (it.isNotBlank()) try { use(JSONObject(it)) } catch (_: JSONException) {} }
        } catch (_: IOException) {}
    }

    private fun append(file: File, line: String) {
        try {
            // A line that was cut off by a dead battery must not swallow this one.
            val cut = file.length() > 0 && java.io.RandomAccessFile(file, "r").use { it.seek(it.length() - 1); it.read() != '\n'.code }
            FileOutputStream(file, true).use { it.write(((if (cut) "\n" else "") + line + "\n").toByteArray()); it.fd.sync() }
        } catch (_: IOException) {}
    }

    /** The same knowledge without its history. */
    private fun compact() {
        val now = lessons.values.map { line("ogren", it.said, it.means) } + refused.map { line("yanlis", it.first, it.second) } +
            doubts.flatMap { (k, n) -> List(minOf(n, DOUBT)) { line("suphe", k, "") } }
        try {
            val part = File(folder, "dersler.yeni")
            part.writeText(now.joinToString("") { it + "\n" })
            java.nio.file.Files.move(part.toPath(), lessonFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {}
    }
}
