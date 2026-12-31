package com.nxg.openclawproot.assistant

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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
        private const val SHOWN_EVENTS = 1000
        private const val MAX_OPEN = 40
        /** Alike enough to ask about, never enough to act on. */
        private const val NEAR = 0.8
        private const val AHEAD = 0.05
        private const val RELATED = 0.95
        private const val RETOLD = 0.6
        /** So often denied that we ask before doing it again. */
        private const val DOUBT = 2
        private val WRONG = setOf("yanlis", "yanlis anladin", "yanlis yaptin", "onu demedim", "bunu demedim", "oyle demedim", "onu istemedim", "bunu istemedim", "yanlis oldu", "yanlis duydun")
        /** Words that answer us. As lessons they would hijack every later answer. */
        private val ANSWERS = setOf("evet", "hayir", "tamam", "yok", "olur", "iptal", "dur", "asistan", "degil", "aynen", "he")
        private val teaching = Regex("^(.+?)\\s+(deyince|dedi[ğg]imde|dedi[ğg]im zaman|dersem)\\s+(.+)$", RegexOption.IGNORE_CASE)

        fun denies(text: String) = CommandParser.fold(text) in WRONG

        private val NO = setOf("hayir", "yok", "yanlis", "yanlis anladin", "yanlis duydun", "yanlis yaptin", "onu demedim", "bunu demedim", "oyle demedim", "onu istemedim", "bunu istemedim", "oyle degil", "o degil")
        private val MEANT = setOf("dedim", "diyorum", "demistim", "demek istedim", "demek istemistim", "istemistim", "yapacaktin")

        /** "Hayır, feneri aç dedim": what was wanted instead. Null when nothing is said but no. */
        fun correction(text: String): String? {
            var words = text.trim().split(Regex("\\s+"))
            fun fold(w: List<String>) = CommandParser.fold(w.joinToString(" ")).trim()
            var denied = false
            while (words.isNotEmpty()) { val n = (2 downTo 1).firstOrNull { it <= words.size && fold(words.take(it)) in NO } ?: break; words = words.drop(n); denied = true }
            if (!denied) return null
            (2 downTo 1).firstOrNull { it < words.size && fold(words.takeLast(it)) in MEANT }?.let { words = words.dropLast(it) }
            return words.joinToString(" ").trim().ifEmpty { null }
        }

        /**
         * Whether a command that came after "hayır" is the answer to it. Going back or home means that
         * the user has given up, unless it sounds like what was said first.
         */
        fun explains(open: String, said: String, steps: List<LocalTask>): Boolean {
            val leaves = steps.all { it is LocalTask.Scroll || it is LocalTask.Numbers || it is LocalTask.Recents || it is LocalTask.Tap || it is LocalTask.Device && it.command.action in setOf(Action.HOME, Action.BACK) }
            return FollowUp.allows(steps) && !Kin.against(open, said) && (!leaves || SecondPass.alike(open, said) >= RETOLD)
        }

        /** "Yolumu göremiyorum deyince feneri aç": what is said, and what it shall mean. */
        fun lesson(text: String): Pair<String, String>? =
            teaching.find(text.trim())?.let { it.groupValues[1].trim() to it.groupValues[3].trim() }

        /** The steps of a lesson. Only what is harmless when it was misheard may be learned. */
        fun steps(means: String): List<LocalTask> = Places.lesson(means) ?: Understanding.of(means).steps.takeIf(FollowUp::allows).orEmpty()

        /**
         * The rules know this sentence. It was then misheard, not misunderstood, and must keep its meaning.
         * "Mask aç" only counts as an app because any word may be the name of one, so that can be learned.
         */
        fun known(said: String) = Understanding.refuses(said) || Understanding.of(said).steps.let { it.isNotEmpty() && it.singleOrNull() !is LocalTask.OpenApp }

        private fun key(text: String) = CommandParser.fold(text).trim()
    }

    /** [at] is 0 for what older versions have learned. */
    class Lesson(val said: String, val means: String, val at: Long = 0)
    class Event(val at: Long, val said: String, val reply: String, val ok: Boolean, val work: Boolean = true, val why: Why = Why.UNKNOWN, val means: String = "", val from: String = "")

    private val lessonFile = File(folder, "dersler.jsonl")
    private val diaryFile = File(folder, "gunluk.jsonl")
    private val oldDiary = File(folder, "gunluk-eski.jsonl")
    private val lessons = LinkedHashMap<String, Lesson>()
    /** What a sentence does not mean. */
    private val refused = HashSet<Pair<String, String>>()
    private val doubts = HashMap<String, Int>()
    private val events = ArrayDeque<Event>()
    private var lines = 0

    init {
        folder.mkdirs()
        read(lessonFile) { apply(it.getString("ne"), it.getString("soz"), it.optString("anlam"), it.optLong("an")); lines++ }
        // Just after a new file was begun, yesterday is still in the old one.
        for (f in if (diaryFile.length() < MAX_DIARY / 4) listOf(oldDiary, diaryFile) else listOf(diaryFile)) read(f) {
            event(Event(it.getLong("an"), it.getString("soz"), it.getString("cevap"), it.getBoolean("oldu"), it.optBoolean("is", true), Why.of(it.optString("neden")), it.optString("anlam"), it.optString("ders")))
        }
        if (lines > 200 + 4 * (lessons.size + refused.size + doubts.size)) compact()
    }

    @Synchronized fun all(): List<Lesson> = lessons.values.toList()

    /** The learned meaning of exactly this sentence. */
    @Synchronized fun recall(said: String): Lesson? = lessons[key(said)]

    /**
     * A learned sentence that says the same with other small words or in another order: "şimdi eve
     * geldim" for "eve geldim". Two lessons that would do different things cancel each other.
     */
    @Synchronized
    fun same(said: String): Lesson? {
        val all = lessons.values.filter { Kin.same(it.said, said) }
        return all.lastOrNull()?.takeIf { l -> all.all { key(it.means) == key(l.means) } && !isRefused(said, l.means) && !known(said) }
    }

    /** A learned sentence that is almost this one, by its words or by its sound. The caller has to ask. */
    @Synchronized
    fun near(said: String): Lesson? {
        if (lessons.isEmpty() || Understanding.refuses(said)) return null
        val best = lessons.values.map { it to if (Kin.related(it.said, said)) RELATED else if (Kin.misheard(it.said, said)) SecondPass.alike(it.said, said) else 0.0 }
            .filter { it.second >= NEAR && !isRefused(said, it.first.means) }.sortedByDescending { it.second }
        val first = best.firstOrNull() ?: return null
        val other = best.firstOrNull { key(it.first.means) != key(first.first.means) }
        return first.first.takeIf { other == null || first.second - other.second >= AHEAD }
    }

    /** The words rule it out, or the user has taught what [means] is for and this sentence is the opposite of that. */
    @Synchronized
    fun against(said: String, means: String): Boolean {
        if (Kin.astray(said, means)) return true
        val taught = lessons.values.filter { key(it.means) == key(means) }
        return taught.any { Kin.against(it.said, said) } && taught.none { Kin.same(it.said, said) || Kin.related(it.said, said) }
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

    /**
     * Writes down what was done, or with [work] false only said. Secrets are left out, the rest never
     * leaves the phone. [ours]: the reply is made of our own words and names of the settings.
     */
    @Synchronized
    fun record(said: String, reply: String, ok: Boolean, work: Boolean = true, ours: Boolean = false, because: Because = Because(Why.UNKNOWN)) {
        fun clean(s: String) = if (Memory.secret(s)) "(gizli)" else s.take(300)
        val e = Event(clock(), clean(said), if (ours) reply.take(300) else clean(reply), ok, work, because.why, clean(because.means), clean(because.from))
        event(e)
        val line = JSONObject().put("an", e.at).put("soz", e.said).put("cevap", e.reply).put("oldu", e.ok).put("is", e.work).apply {
            if (e.why != Why.UNKNOWN) put("neden", e.why.id)
            if (e.means.isNotEmpty()) put("anlam", e.means)
            if (e.from.isNotEmpty()) put("ders", e.from)
        }.toString()
        disk.execute {
            if (diaryFile.length() > MAX_DIARY) diaryFile.renameTo(oldDiary.also { it.delete() })
            append(diaryFile, line)
        }
    }

    /** The user does not want this diary any more. What was taught stays. */
    @Synchronized
    fun clearDiary() {
        events.clear()
        disk.execute { diaryFile.delete(); oldDiary.delete() }
    }

    /** What was said and led to nothing, the newest first. The night thinks about it once more. */
    @Synchronized
    fun unsolved(): List<String> = events.asReversed().filter { !it.ok && it.work && it.said.length in 6..MAX_LENGTH && !it.said.startsWith("(") && " " in it.said.trim() }
        .map { it.said }.distinctBy(::key).filter { said -> key(said) !in lessons && lessons.values.none { Kin.same(it.said, said) } && !known(said) }.take(MAX_OPEN)

    private fun diary() = Diary(events.toList(), lessons.values.toList(), clock(), events.size == SHOWN_EVENTS)

    /** Looks into its own notes: "neden yaptın", "neyi anlamadın", "dün ne yaptın", "ne öğrendin". */
    @Synchronized fun answer(question: String): String? = if (Diary.kind(question) == null) null else diary().answer(question)

    /** The sentence we ask back about after "neyi anlamadın". */
    @Synchronized fun puzzle(question: String): String? = if (Diary.kind(question) == Diary.Kind.LOST) diary().puzzle(question) else null

    private fun event(e: Event) { events.addLast(e); if (events.size > SHOWN_EVENTS) events.removeFirst() }

    private fun change(what: String, said: String, means: String) {
        val now = clock()
        apply(what, said, means, now)
        val line = line(what, said, means, now)
        disk.execute { append(lessonFile, line) }
    }

    private fun apply(what: String, said: String, means: String, at: Long) {
        val k = key(said)
        when (what) {
            "ogren" -> { lessons.remove(k); lessons[k] = Lesson(said, means, at); refused.remove(k to key(means)); doubts.remove(k) }
            "yanlis" -> { if (key(lessons[k]?.means ?: "") == key(means)) lessons.remove(k); refused.add(k to key(means)) }
            "suphe" -> doubts[k] = (doubts[k] ?: 0) + 1
            "dogru" -> doubts.remove(k)
            "unut" -> lessons.remove(k)
        }
    }

    private fun line(what: String, said: String, means: String, at: Long = 0) = JSONObject().put("ne", what).put("soz", said).put("anlam", means).apply { if (at > 0) put("an", at) }.toString()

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
        val now = lessons.values.map { line("ogren", it.said, it.means, it.at) } + refused.map { line("yanlis", it.first, it.second) } +
            doubts.flatMap { (k, n) -> List(minOf(n, DOUBT)) { line("suphe", k, "") } }
        try {
            val part = File(folder, "dersler.yeni")
            part.writeText(now.joinToString("") { it + "\n" })
            java.nio.file.Files.move(part.toPath(), lessonFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {}
    }
}
