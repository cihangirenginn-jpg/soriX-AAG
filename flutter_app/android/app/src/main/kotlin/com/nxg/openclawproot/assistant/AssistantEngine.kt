package com.nxg.openclawproot.assistant

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors

/**
 * Shared by the voice service and the UI. It lives outside Flutter on purpose: commands
 * keep working when the screen is closed and only the service is alive.
 */
object AssistantEngine {
    private const val ARMED_MS = 8000L
    private const val CONFIRM_MS = 30000L
    private const val REMEMBER_MS = 60000L
    /** Longer than usual: we speak the question first. */
    private const val ANSWER_MS = 13000L
    /** Three names have to be read out and thought about first. */
    private const val CHOOSE_MS = 22000L
    private const val CLEAR_ALIKE = 0.75
    private const val MAX_LOG = 50
    private const val SHOW_MS = 6000L
    private const val MOST_TRIES = 2
    private const val WAKE_MS = 10000L
    /** It was heard well, but was no request: "bugün çok yoruldum". */
    const val NOTHING_TO_DO = "Seni duydum ama bunun için yapabileceğim bir iş bulamadım"
    const val NOT_UNDERSTOOD = "Bunu yapamıyorum ya da yanlış duydum"
    private val CANCEL = setOf("iptal", "hayir")

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val log = ArrayDeque<Map<String, Any>>()
    private var armedUntil = 0L
    /** After an answer the next command needs no wake word. */
    val followUp = FollowUp()
    /** What we asked "... mi dedin?" about. */
    private var guessed: List<Choice> = emptyList()
    private var guessedAt = 0L
    /** The user's own words for it. Learned with their "evet". */
    private var guessedSaid = ""
    @Volatile private var brain: Brain? = null
    private var lessons: List<Map<String, String>> = emptyList()
    /** What was done last and why, for "yanlis". [Done.means] is null when the rules had decided. */
    private class Done(val said: String, val means: String?, val at: Long)
    private var done: Done? = null
    /** We asked what this should have meant. The next command is the answer. */
    private var teaching = ""
    private var teachingAt = 0L
    /** How often something else failed since we asked. After that the talk has moved on. */
    private var tries = 0
    /** This was not understood. What works right after it is perhaps the same wish in other words. */
    private var missed = ""
    private var missedAt = 0L
    /** The answer to our question was not clear, and we have said so once. */
    private var askedAgain = false
    private var pending: List<Command> = emptyList()
    private var pendingText = ""
    private var pendingUntil = 0L
    /** For "biraz daha" and for the answer to a question of ours. Forgotten quickly, the talk moves on. */
    private var last: Command? = null
    private var lastRun: String? = null
    private var lastAt = 0L
    private var asked: Topic? = null
    private var askedAt = 0L
    private var voice = "off"
    private var root = "unknown"
    private var partial = ""
    /** What was heard, in syllables. While somebody speaks, and a moment longer so it can be read. */
    private var syllables = ""
    private var heardSyllables = ""
    private var chat = "off"
    private var speaking = false
    /** The language model is looking for what was meant. */
    private var thinking = false
    /** Counts what was said to us, so a late idea does not answer something newer. */
    @Volatile private var turn = 0
    private var hasKey = false
    private var look = false
    private var localOnly = true
    private var spoken = true
    private var language = "tr"
    private var notes: List<String> = emptyList()

    @Volatile var uiVisible = false
    /** Called on the main thread with a full state snapshot. */
    var listener: ((Map<String, Any>) -> Unit)? = null

    @Synchronized
    fun snapshot(): Map<String, Any> {
        val now = SystemClock.elapsedRealtime()
        return mapOf(
            "voice" to voice,
            "root" to root,
            "partial" to partial,
            "syllables" to syllables,
            "chat" to chat,
            "speaking" to speaking,
            "thinking" to thinking,
            "hasKey" to hasKey,
            "screen" to ScreenService.enabled,
            "canLook" to ScreenService.canLook,
            "look" to look,
            "localOnly" to localOnly,
            "spoken" to spoken,
            "language" to language,
            "notes" to notes,
            "lessons" to lessons,
            "night" to Night.working,
            "notebook" to notebook,
            "model" to ModelStore.map(),
            "armed" to (now < armedUntil || followUp.isOpen(now)),
            "pending" to if (pending.isNotEmpty() && now < pendingUntil) pendingText else "",
            "log" to log.toList()
        )
    }

    /** What was heard, only in test builds: a normal build never writes down what was said in the room. */
    fun trace(context: Context, line: () -> String) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) android.util.Log.i("Heard", line())
    }

    /** The user tapped our question, so the screen should show the notebook. */
    private var notebook = false
    fun showNotebook(value: Boolean) {
        synchronized(this) { notebook = value }
        publish()
    }

    fun publish() = main.post { listener?.invoke(snapshot()) }

    fun setVoice(state: String) {
        synchronized(this) { voice = state; if (state == "off") { partial = ""; armedUntil = 0; followUp.close() } }
        publish()
    }

    fun setChat(state: String) {
        synchronized(this) { chat = state; if (state == "off") speaking = false }
        publish()
    }

    fun setSpeaking(value: Boolean) {
        synchronized(this) { if (speaking == value) return; speaking = value }
        publish()
    }

    fun refreshKey(context: Context) {
        val present = SecretStore.hasGeminiKey(context)
        synchronized(this) { hasKey = present }
        publish()
    }

    fun refreshLook(context: Context) {
        val on = ScreenService.mayLook(context)
        synchronized(this) { look = on }
        publish()
    }

    fun refreshLocal(context: Context) {
        val on = LocalMode.on(context)
        synchronized(this) { localOnly = on }
        publish()
    }

    fun refreshLanguage(context: Context) {
        val code = Language.of(context)
        synchronized(this) { language = code }
        publish()
    }

    fun refreshSpeaker(context: Context) {
        val on = Speaker.on(context)
        synchronized(this) { spoken = on }
        publish()
    }

    fun refreshMemory(context: Context) {
        val all = Conversation.memory(context).all()
        val learned = brain(context).all().map { mapOf("said" to it.said, "means" to it.means) }
        val changed = synchronized(this) { (lessons != learned).also { notes = all; lessons = learned } }
        if (changed) Reason.learned(context)
        publish()
    }

    fun brain(context: Context): Brain =
        brain ?: synchronized(this) { brain ?: Brain(java.io.File(context.applicationContext.filesDir, "beyin")).also { brain = it } }

    /** Adds to the list on the screen and to the diary. Texts for other apps are not ours to keep. */
    private fun note(shown: String, reply: String, ok: Boolean, steps: List<LocalTask> = emptyList(), work: Boolean = true, ours: Boolean = false, keep: Boolean = true, because: Because = Because(Why.UNKNOWN)) {
        add(shown, reply, ok)
        if (!diary || !keep) return
        val foreign = steps.any { it is LocalTask.Type || it is LocalTask.Search || it is LocalTask.Web || it is LocalTask.Dial }
        brain?.record(if (foreign) "(yazı)" else shown, if (foreign) "Yazı işi yapıldı" else reply, ok, work, ours, if (foreign) Because(Why.UNKNOWN) else because)
    }

    /** Whether the user lets us keep a diary of the commands. */
    @Volatile private var diary = true
    fun refreshAccess(context: Context) { diary = Access.may(context, Source.COMMANDS) }

    private val writer = Executors.newSingleThreadExecutor()
    /** Small things for the disk that nobody waits for. */
    fun quietly(work: () -> Unit) = writer.execute { try { work() } catch (e: RuntimeException) { android.util.Log.w("Quietly", e) } }

    /** A command that worked is something the user does, and may become a habit. */
    private fun trail(context: Context, steps: List<LocalTask>) {
        val step = steps.singleOrNull() ?: return
        if (diary && FollowUp.allows(steps)) quietly { Mine.name(context, step)?.let { Watch.trail(context).add(listOf(Seen(System.currentTimeMillis(), "is:$it"))) } }
    }

    /** Does what the user has approved to be done alone. Without a sound, it may be in the middle of the night. */
    fun habit(context: Context, e: Notebook.Entry) {
        val steps = Brain.steps(e.does)
        if (!Notebook.harmless(e.does) || Conversation.inCall(context)) return
        worker.execute {
            Watch.ours()
            val results = steps.map { if (it is LocalTask.Device) DeviceActions(context).execute(it.command) else CatalogActions(context).run((it as LocalTask.Run).id) }
            val text = results.joinToString(", ") { it.message }
            note("Alışkanlığın: ${e.does}", text, results.all { it.ok }, because = Because(Why.HABIT, e.does))
            if (!uiVisible) ScreenService.instance?.say("Alışkanlığın: $text")
        }
    }

    /** [keep] is false for what belongs to the user's calendar: it is said and shown, but not written down. */
    private fun tell(context: Context, shown: String, message: String, listen: Boolean, keep: Boolean = true) {
        note(shown, message, true, work = false, keep = keep)
        if (!uiVisible) ScreenService.instance?.say(message)
        Speaker.say(context, message)
        if (listen) listenOn(context)
    }

    /** Teaching, denying, questions about the notes, and what was learned before. True when that was all. */
    private fun fromNotes(context: Context, said: String, shown: String, talk: Boolean): Boolean {
        if (said.isBlank()) return false
        val brain = brain(context)
        if (corrected(context, said, talk)) return true
        if (Brain.denies(said)) {
            val wrong = synchronized(this) { done?.takeIf { SystemClock.elapsedRealtime() - it.at < REMEMBER_MS }.also { done = null } } ?: return false
            brain.wrong(wrong.said, wrong.means)
            refreshMemory(context)
            wonder(wrong.said)
            tell(context, shown, "Yanlış anladım, not ettim. Ne yapmamı istemiştin?", false)
            if (talk) arm(ANSWER_MS)
            return true
        }
        Brain.lesson(said)?.let { (words, means) ->
            val problem = brain.teach(words, means)
            refreshMemory(context)
            tell(context, shown, problem ?: "Öğrendim. \"$words\" deyince: $means", talk)
            return true
        }
        if (Diary.kind(said) != null && !diary) { tell(context, shown, "Komut günlüğü kapalı, bu yüzden hatırlamıyorum", talk); return true }
        brain.puzzle(said)?.let { open ->
            wonder(open)
            tell(context, shown, brain.answer(said)!!, false)
            if (talk) arm(ANSWER_MS)
            return true
        }
        (brain.answer(said) ?: Watch.notebook(context).answer(said))?.let { synchronized(this) { teaching = "" }; tell(context, shown, it, talk); return true }
        if (Agenda.day(said) != null) {
            worker.execute { Agenda.answer(context, said)?.let { answer -> main.post { tell(context, shown, answer, talk, keep = false) } } }
            return true
        }
        People.wanted(said)?.takeIf { Access.may(context, Source.CONTACTS) }?.let { name ->
            val person = People.find(context, name) ?: return@let
            question(context, said, "${person.first} kişisini ara", listOf(LocalTask.Dial(person.first, person.second)), "istedin")
            return true
        }
        val exact = brain.recall(said)
        val known = exact ?: brain.same(said) ?: return false
        val steps = Brain.steps(known.means)
        if (steps.isEmpty()) return false
        runLocal(context, steps, shown, talk, means = known.means, said = said, because = if (exact != null) Because(Why.LESSON, known.means) else Because(Why.SAME, known.means, known.said))
        return true
    }

    /** The next command says what [said] should have meant. */
    @Synchronized private fun wonder(said: String) { teaching = said; teachingAt = SystemClock.elapsedRealtime(); tries = 0 }

    /** "Hayır, sesi kıs": the no and what was wanted instead in one breath. */
    private fun corrected(context: Context, said: String, talk: Boolean): Boolean {
        val instead = Brain.correction(said) ?: return false
        val brain = brain(context)
        val now = SystemClock.elapsedRealtime()
        val (choices, words, wrong) = synchronized(this) { Triple(if (now - guessedAt < CONFIRM_MS) guessed else emptyList(), guessedSaid, done?.takeIf { now - it.at < REMEMBER_MS }) }
        if (choices.isEmpty() && wrong == null) return false
        if (understand(instead).steps.isEmpty() && brain.recall(instead) == null && brain.same(instead) == null) return false
        synchronized(this) { guessed = emptyList(); done = null }
        if (choices.isNotEmpty()) deny(context, choices, words) else { brain.wrong(wrong!!.said, wrong.means); wonder(wrong.said) }
        refreshMemory(context)
        submit(context, instead, instead, talk)
        return true
    }

    /** None of [choices] was meant by [words]. */
    private fun deny(context: Context, choices: List<Choice>, words: String) {
        val known = Brain.known(words)
        if (words.isNotEmpty()) {
            for (c in choices) if (c.steps.none { it is LocalTask.Dial }) brain(context).wrong(words, c.means.takeUnless { known })
            if (!known) wonder(words)
        }
        note(choices.joinToString(", ") { it.shown }, "Tamam, yapmadım", true, choices.flatMap { it.steps }, work = false, because = Because(Why.DENIED))
    }

    /** Asks before doing. "Evet" does it and is remembered, "hayir" is remembered too. */
    private fun question(context: Context, said: String, perhaps: String, steps: List<LocalTask>, verb: String = "dedin", means: String = perhaps) {
        synchronized(this) { guessed = listOf(Choice(perhaps, means, steps)); guessedSaid = said; guessedAt = SystemClock.elapsedRealtime(); askedAgain = false }
        note(said, "\"$perhaps\" mı $verb?", true, steps, work = false, ours = true, because = Because(Why.ASKED, perhaps))
        if (!uiVisible) ScreenService.instance?.say("\"$perhaps\" mı $verb?")
        Speaker.say(context, "$perhaps, bunu mu $verb?")
        arm(ANSWER_MS)
    }

    /** Asks which of several is meant. "Iki", its name, or "hicbiri" answers it. */
    private fun choose(context: Context, said: String, choices: List<Choice>) {
        choices.singleOrNull()?.let { return question(context, said, it.shown, it.steps, "istedin", it.means) }
        synchronized(this) { guessed = choices; guessedSaid = said; guessedAt = SystemClock.elapsedRealtime(); askedAgain = false }
        note(said, "Hangisi?\n" + Places.list(choices), true, work = false, ours = true, because = Because(Why.ASKED, choices[0].shown))
        if (!uiVisible) ScreenService.instance?.say("Hangisi?\n" + Places.list(choices), CHOOSE_MS)
        Speaker.say(context, Places.question(choices))
        arm(CHOOSE_MS)
    }

    /** Our name was heard: what the phone has to offer may be needed in a moment. */
    fun warm(context: Context) {
        val app = context.applicationContext
        worker.execute { Places.of(app) }
    }

    private fun noApp(name: String) = "\"$name\" adında bir uygulama bulamadım"

    /** Whether the only thing asked for is an app that this phone does not have by that name. */
    private fun unknownApp(steps: List<LocalTask>): String? =
        (steps.singleOrNull() as? LocalTask.OpenApp)?.name?.takeIf { ScreenService.instance?.hasApp(it) == false }

    /**
     * Nothing here knows the sentence, so the language model may say what it is about, and the phone
     * is searched for a place with such a name. The model is only believed as far as a question.
     * [heard] when something already sounds a little like a command: then only something good is
     * better. [app] is the name of an app that is not there. [otherwise] is what happens without an idea.
     */
    private fun think(context: Context, said: String, heard: Boolean, app: String? = null, talk: Boolean = true, otherwise: () -> Unit) {
        val mine = turn
        synchronized(this) { thinking = true }
        publish()
        if (!uiVisible) ScreenService.instance?.say("Düşünüyorum")
        // The threads this may run on have nothing above them that would catch a mistake.
        fun decide(thought: Reason.Thought?) {
            val idea = thought?.idea
            val brain = brain(context)
            val hits = try {
                if (Understanding.refuses(said)) emptyList() else Places.of(context).find(said, 2 * Places.MOST).filter { !brain.isRefused(said, Places.choice(it.place).means) }
            } catch (e: RuntimeException) { android.util.Log.w("Places", "search failed", e); emptyList() }
            val near = try { app?.let { Places.app(it, Places.apps(context)) }?.let { "$it uygulamasını aç" } } catch (_: RuntimeException) { null }
            main.post {
                if (mine != turn) return@post
                synchronized(this) { thinking = false }
                publish()
                val does = idea?.let { i -> Brain.steps(i.words).takeIf { it.isNotEmpty() && !brain.isRefused(said, i.words) && !brain.against(said, i.words) }?.let { Choice(i.words, i.words, it) } }
                val place = Places.clear(hits)
                val fitting = thought?.fitting(heard).orEmpty().filter { !brain.isRefused(said, it) && !brain.against(said, it) }.mapNotNull { w ->
                    Brain.steps(w).takeIf { it.isNotEmpty() && unknownApp(it) == null }?.let { Choice(w.removePrefix("ayar: "), w, it) }
                }
                val choices = Places.offer(idea, does, hits, heard, fitting)
                when {
                    near != null && !brain.isRefused(said, near) && Brain.steps(near).isNotEmpty() -> question(context, said, near, Brain.steps(near))
                    place != null -> runLocal(context, listOf(LocalTask.Go(place.name)), said, talk, said = said, because = Because(Why.PLACE, place.name))
                    choices.isNotEmpty() -> choose(context, said, choices)
                    // It is sure that this was no request, so a guess by the sound would only be silly.
                    idea != null && idea.words.isEmpty() && idea.sure >= Reason.SURER -> fail(context, said, NOTHING_TO_DO, talk = true)
                    else -> otherwise()
                }
            }
        }
        if (Reason.available(context) && !Memory.secret(said)) Reason.ask(context, said, ::decide) else worker.execute { decide(null) }
    }

    /** Something new was said to us, whatever is still being thought about is over. */
    private fun next() {
        synchronized(this) { turn++; if (!thinking) return; thinking = false }
        publish()
    }

    /** The answer to [question]. */
    private fun answered(context: Context, said: String, talk: Boolean): Boolean {
        if (corrected(context, said, talk)) return true
        val (choices, words) = synchronized(this) {
            ((if (SystemClock.elapsedRealtime() - guessedAt < CONFIRM_MS) guessed else emptyList()) to guessedSaid).also { guessed = emptyList() }
        }
        if (choices.isEmpty()) return false
        val brain = brain(context)
        val only = choices.singleOrNull()
        when (CommandParser.fold(said)) {
            "evet", "evet evet", "aynen", "he", "hi hi", "dogru", "evet dogru" ->
                if (only != null) chosen(context, only, words, talk)
                else {
                    // "Evet" to three things says nothing.
                    synchronized(this) { guessed = choices; guessedAt = SystemClock.elapsedRealtime() }
                    Speaker.say(context, "Numarasını söyle")
                    if (talk) arm(ANSWER_MS)
                }
            "hayir", "yok", "degil", "hayir degil", "hicbiri", "hicbirisi", "hayir hicbiri" -> {
                deny(context, choices, words)
                Speaker.say(context, "Tamam. Ne yapmamı istemiştin?")
                if (talk) arm(ANSWER_MS)
            }
            else -> {
                val picked = if (only == null) Places.pick(said, choices) else null
                if (picked != null) { chosen(context, picked, words, talk); return true }
                // A short word that means nothing else was the answer, only badly heard. Ask once more and keep the choices.
                val short = CommandParser.fold(said).split(" ").let { it.size <= (if (only == null) 2 else 1) && it[0].isNotEmpty() }
                if (askedAgain || !short || understand(said).let { it.steps.isNotEmpty() || it.ask != null } || Understanding.appNamed(said) != null || brain.recall(said) != null || brain.same(said) != null || Diary.kind(said) != null) return false
                synchronized(this) { guessed = choices; guessedAt = SystemClock.elapsedRealtime(); askedAgain = true }
                val again = if (only != null) "Evet mi, hayır mı?" else "Anlayamadım. Numarasını söyle ya da hiçbiri de."
                if (!uiVisible) ScreenService.instance?.say(if (only != null) again else again + "\n" + Places.list(choices), CHOOSE_MS)
                Speaker.say(context, again)
                if (talk) arm(ANSWER_MS)
            }
        }
        return true
    }

    private fun chosen(context: Context, choice: Choice, words: String, talk: Boolean) {
        val brain = brain(context)
        // A title belongs to its screen, it is not a command for everywhere. A name belongs to the contacts.
        val title = choice.steps.singleOrNull().let { it is LocalTask.Tap || it is LocalTask.Dial }
        if (Brain.known(words)) brain.right(words) else if (!title) brain.teach(words, choice.means)
        refreshMemory(context)
        runLocal(context, choice.steps, choice.shown, talk, means = choice.means.takeUnless { title || Brain.known(words) }, said = words, because = Because(Why.YES, choice.shown))
    }

    /**
     * After something was done: what "yanlis" would be about, and the answer to what we asked. Returns
     * what has been learned from it. That is always said, so the user can take it back with "yanlış".
     */
    private fun learn(context: Context, said: String, means: String?, steps: List<LocalTask>, ok: Boolean): String {
        // It did not work, so the user will probably try again.
        if (!ok) { missedAgain(); return "" }
        val now = SystemClock.elapsedRealtime()
        val (open, lost) = synchronized(this) {
            done = Done(said, means, now)
            val pair = teaching.takeIf { it.isNotEmpty() && now - teachingAt < REMEMBER_MS } to missed.takeIf { it.isNotEmpty() && now - missedAt < REMEMBER_MS }
            teaching = ""; missed = ""
            pair
        }
        val does = means ?: said
        if (open != null) {
            if (!Brain.explains(open, said, steps) || brain(context).teach(open, does) != null) return ""
            synchronized(this) { done = Done(open, does, now) }
            refreshMemory(context)
            return ". Bundan sonra \"$open\" deyince bunu yaparım"
        }
        // Nobody said that it belongs together, so it only becomes a question in the notebook.
        if (lost != null && diary && " " in lost && !Memory.secret(lost) && Brain.explains(lost, said, steps) && Brain.steps(does).isNotEmpty() && !Brain.known(lost) && !brain(context).isRefused(lost, does))
            quietly { Watch.notebook(context).idea(lost, does, does.removePrefix("ayar: "), System.currentTimeMillis()) }
        return ""
    }

    @Synchronized private fun missedAgain() { if (++tries >= MOST_TRIES) teaching = "" }

    fun setPartial(text: String) {
        synchronized(this) { if (partial == text) return; partial = text; if (text.isNotEmpty()) syllables = Syllables.shown(text) }
        publish()
        if (text.isEmpty()) main.postDelayed({
            val over = synchronized(this) { partial.isEmpty() && syllables.isNotEmpty() && SystemClock.elapsedRealtime() - syllablesAt >= SHOW_MS }
            if (over) { synchronized(this) { syllables = "" }; publish() }
        }, SHOW_MS + 50)
    }

    private var syllablesAt = 0L

    /** The careful second hearing replaces the quick first one. */
    private fun showSyllables(heard: SecondPass.Heard) {
        synchronized(this) {
            heardSyllables = if (heard.clear) Syllables.shown(SecondPass.request(heard.free)) else heard.syllables.replace(" ", "·")
            if (heardSyllables.isNotEmpty()) syllables = heardSyllables
            syllablesAt = SystemClock.elapsedRealtime()
        }
        publish()
    }

    /** Accept the next sentence without the wake word. */
    fun arm(forMs: Long = ARMED_MS) {
        synchronized(this) { armedUntil = SystemClock.elapsedRealtime() + forMs }
        publish()
        // Refresh once the window closes, so the UI stops showing "armed".
        main.postDelayed({ publish() }, forMs + 50)
    }

    /**
     * [confident] tells whether the offline model was sure. [audio] is the sentence itself, so a
     * request it does not cover is heard again with [again], and only then may go to Gemini.
     */
    fun onSpeech(
        context: Context, text: String, confident: Boolean, audio: ByteArray, called: Boolean = true,
        again: (ByteArray) -> SecondPass.Heard
    ) {
        val clean = text.replace("[unk]", " ").trim()
        setPartial("")
        val armed = synchronized(this) { SystemClock.elapsedRealtime() < armedUntil }
        val following = !armed && followUp.isOpen(SystemClock.elapsedRealtime())
        trace(context) { "first \"$text\" sure=$confident called=$called armed=$armed following=$following ${audio.size / 32} ms" }
        if (clean.isEmpty() && !((armed || following) && text.isNotBlank())) return
        val afterWake = CommandParser.afterWakeWord(clean)
        if (afterWake != null && called) wake(context)
        // The closed list can be sure of the wrong command, so the good ear is asked whenever there is one.
        fun plain(s: String) = confident && !Ear.ready && !LocalParser.mentionsScreen(s) && understand(s).steps.let { it.isNotEmpty() && it.all { step -> step is LocalTask.Device } }
        when {
            // Still only our name. We are listening already.
            afterWake != null && afterWake.isEmpty() && armed && confident -> arm()
            afterWake != null && plain(afterWake) -> submit(context, afterWake, clean, talk = true)
            // Television talk can sound a little like the wake word. That must not open the microphone to Google.
            afterWake != null && !called -> {}
            afterWake == null && armed && (plain(clean) || CommandParser.fold(clean) in CANCEL) -> submit(context, clean, clean, talk = true)
            // One word is too little to be sure when nobody called us.
            afterWake == null && following && plain(clean) && (" " in clean || Understanding.asks(clean)) -> submit(context, clean, clean, talk = true)
            afterWake == null && following -> followed(context, again(audio))
            afterWake == null && !armed -> {} // Not addressed to us: drop it without logging what was said in the room.
            // Only the wake word, clearly heard: nothing to work out.
            (afterWake != null && (!afterWake.isEmpty() || !confident) || armed && afterWake == null) && local(context, again(audio)) -> {}
            Conversation.available(context) -> {
                beep(ToneGenerator.TONE_PROP_BEEP)
                // Only the wake word: nothing to forward yet, just start listening.
                Conversation.start(context, speech = if (afterWake != null && afterWake.isEmpty() && confident) null else audio)
            }
            else -> {
                arm()
                // Not into the middle of the sentence.
                main.postDelayed({ if (synchronized(this) { partial.isEmpty() && SystemClock.elapsedRealtime() < armedUntil }) beep(ToneGenerator.TONE_PROP_BEEP) }, 700)
            }
        }
    }

    /** Whoever calls us wants to see the answer. The lock screen, if there is one, stays. */
    private fun wake(context: Context) {
        val power = context.getSystemService(android.os.PowerManager::class.java)
        if (power.isInteractive) return
        try {
            @Suppress("DEPRECATION") // The replacement needs an activity, and we have none in the background.
            power.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP or
                android.os.PowerManager.ON_AFTER_RELEASE, "sorix:uyan").acquire(WAKE_MS)
        } catch (_: RuntimeException) {}
        // Newer Androids may refuse that to an app in the background.
        main.postDelayed({ if (!power.isInteractive) worker.execute { RootShell.run("input keyevent KEYCODE_WAKEUP") } }, 300)
    }

    /** What the words mean on the screen in front: a title to tap, or a page of the settings we are in. */
    private fun onScreen(context: Context, heard: SecondPass.Heard, said: String): Pair<ScreenContext.Hit?, List<LocalTask>> {
        val view = ScreenService.instance?.view ?: return null to emptyList()
        val brain = brain(context)
        val left = ScreenContext.View(view.app, view.titles.filter { !brain.isRefused(said, it.substringBefore(',').trim()) })
        val hit = ScreenContext.find(said, if (heard.sure) SecondPass.request(heard.screen) else "", left, if (heard.catalogSure) SecondPass.request(heard.catalog) else "",
            if (heard.titlesSure) SecondPass.request(heard.titles) else "", SecondPass.request(heard.titles), heard.clear)
        return hit to if (view.app == ScreenContext.SETTINGS) ScreenContext.page(said) else emptyList()
    }

    /** The good ear heard exactly the name of something on the screen. */
    private fun named(heard: SecondPass.Heard, said: String, steps: List<LocalTask>) =
        heard.clear && ScreenContext.beats(steps) && ScreenService.instance?.view?.let { ScreenContext.exact(said, it) } != null

    /** The next command after an answer. Everything that is not clearly one is talk in the room: no answer, no record. */
    private fun followed(context: Context, heard: SecondPass.Heard) {
        trace(context) { "follow \"${heard.free}\" / \"${heard.screen}\" ${heard.sure} / \"${heard.catalog}\" ${heard.catalogSure}" }
        showSyllables(heard)
        val said = SecondPass.request(heard.free)
        // "Neden yaptın" is asked right after it was done, and nobody says our name for that.
        if ((Brain.denies(said) || Brain.correction(said) != null || Diary.plain(said)) && fromNotes(context, said, said, true)) return
        (brain(context).recall(said) ?: brain(context).same(said))?.let { if (fromNotes(context, said, said, true)) return }
        if (FollowUp.ends(said)) { followUp.close(); beep(ToneGenerator.TONE_PROP_ACK); publish(); return }
        val steps = SecondPass.understand(heard, ScreenService.instance?.numbered == true, before(), minuteOfDay()).steps
        val shown = shown(heard, said)
        // Nobody called us, so only somebody who is busy in the settings is taken at a bare word.
        if ((ScreenContext.yields(steps) || named(heard, said, steps)) && ScreenService.instance?.view?.app == ScreenContext.SETTINGS) {
            val (hit, page) = onScreen(context, heard, said)
            if (hit?.sure == true) { runLocal(context, listOf(LocalTask.Tap(hit.title, null)), shown, talk = true, called = false, means = hit.title, said = said, because = Because(Why.SCREEN, hit.title)); return }
            if (steps.isEmpty() && page.isNotEmpty()) { runLocal(context, page, shown, talk = true, called = false); return }
        }
        if (FollowUp.allows(steps)) runLocal(context, steps, shown, talk = true, called = false)
    }

    /** "Dur" and "kapat", said to us, when there is nothing more exact they could mean. */
    private fun ended(context: Context, said: String, meaning: Meaning, talk: Boolean): Boolean {
        if (meaning.steps.isNotEmpty()) return false
        if (FollowUp.ends(said)) {
            Speaker.stop()
            synchronized(this) { armedUntil = 0 }
            followUp.close()
            note(said, "Tamam", true, work = false)
            beep(ToneGenerator.TONE_PROP_ACK)
            return true
        }
        if (!FollowUp.leaves(said)) return false
        // A button with that name is what they are looking at.
        if (talk && ScreenService.instance?.view?.titles.orEmpty().any { CommandParser.fold(it) == "kapat" }) return false
        val numbers = ScreenService.instance?.numbered == true
        runLocal(context, listOf(if (numbers) LocalTask.Numbers(false) else LocalTask.Device(Command(Action.HOME))), said, talk)
        return true
    }

    /** Every hearing can be empty, but the user should always see what was heard. */
    private fun shown(heard: SecondPass.Heard, said: String) =
        said.ifEmpty { SecondPass.request(heard.screen).ifEmpty { SecondPass.request(heard.catalog) } }

    /** Listen on without the wake word, unless the user is talking to somebody on the phone. */
    private fun listenOn(context: Context) {
        if (Conversation.inCall(context) || Conversation.active) return
        followUp.open(SystemClock.elapsedRealtime())
        publish()
        main.postDelayed({ publish() }, FollowUp.OPEN_MS + 50)
    }

    /** Tries to do the request on the phone itself. False when Gemini, or another try, has to take over. */
    private fun local(context: Context, heard: SecondPass.Heard): Boolean {
        trace(context) { "called \"${heard.free}\" / \"${heard.screen}\" ${heard.sure} / \"${heard.catalog}\" ${heard.catalogSure}" }
        showSyllables(heard)
        next()
        val said = SecondPass.request(heard.free)
        val meaning = SecondPass.understand(heard, ScreenService.instance?.numbered == true, before(), minuteOfDay(), called = true).let {
            if (it.steps.isEmpty() && heard.agreed && !Understanding.refuses(said)) understand(SecondPass.request(heard.catalog)) else it
        }
        val shown = shown(heard, said)
        if (answered(context, said, talk = true) || ended(context, said, meaning, talk = true) || fromNotes(context, said, shown, talk = true)) return true
        val brain = brain(context)
        val (hit, page) = if (ScreenContext.yields(meaning.steps) || named(heard, said, meaning.steps)) onScreen(context, heard, said) else null to emptyList()
        if (hit?.sure == true) { runLocal(context, listOf(LocalTask.Tap(hit.title, null)), shown, talk = true, means = hit.title, said = said, because = Because(Why.SCREEN, hit.title)); return true }
        if (meaning.steps.isEmpty() && meaning.ask == null && page.isNotEmpty()) { runLocal(context, page, shown, talk = true); return true }
        if (Places.named(said, meaning.steps) && !Conversation.available(context)) { think(context, said, false) { runLocal(context, meaning.steps, shown, talk = true) }; return true }
        val app = unknownApp(meaning.steps)
        if (app != null && !Conversation.available(context)) { think(context, said, false, app) { fail(context, shown, noApp(app), talk = true) }; return true }
        if (meaning.steps.isNotEmpty()) {
            if (brain.doubtful(shown) && FollowUp.allows(meaning.steps)) { question(context, shown, shown, meaning.steps); return true }
            runLocal(context, meaning.steps, shown, talk = true)
            return true
        }
        if (meaning.ask != null && !Conversation.available(context)) { ask(context, meaning.ask, shown); return true }
        brain.near(said)?.let { l -> Brain.steps(l.means).takeIf { it.isNotEmpty() }?.let { question(context, said, l.means, it); return true } }
        // What the good ear wrote down clearly is not made into something that only sounds like it.
        val sound = SecondPass.bySound(heard)?.takeUnless { brain.isRefused(said, it.first.text) || heard.clear && SecondPass.alike(said, it.first.text) < CLEAR_ALIKE }
        if (sound != null && sound.second) { runLocal(context, sound.first.steps, sound.first.text, talk = true, means = sound.first.text, said = said, because = Because(Why.SOUND, sound.first.text)); return true }
        // The screen in front is a better hint than the sound of some command from anywhere.
        if (hit != null && meaning.ask == null) { question(context, said, hit.title, listOf(LocalTask.Tap(hit.title, null))); return true }
        if (sound == null && said.isEmpty() || Conversation.available(context)) return false
        Understanding.appNamed(said)?.let { runLocal(context, listOf(it), said, talk = true); return true }
        val guess = sound?.let { it.first.text to it.first.steps } ?: SecondPass.guess(heard, ScreenService.instance?.numbered == true)?.takeUnless { brain.isRefused(said, it.first) }
        think(context, said, sound != null) {
            if (guess != null) question(context, said, guess.first, guess.second) else fail(context, said, NOT_UNDERSTOOD, talk = true)
        }
        return true
    }

    private fun minuteOfDay() = java.util.Calendar.getInstance().run { get(java.util.Calendar.HOUR_OF_DAY) * 60 + get(java.util.Calendar.MINUTE) }

    @Synchronized
    private fun before(): Before {
        val now = SystemClock.elapsedRealtime()
        val fresh = now - lastAt < REMEMBER_MS
        return Before(last.takeIf { fresh }, asked.takeIf { now - askedAt < ANSWER_MS }, lastRun.takeIf { fresh })
    }

    private fun understand(text: String) = Understanding.of(text, ScreenService.instance?.numbered == true, before(), minuteOfDay())

    @Synchronized
    private fun remember(command: Command?, run: String? = null) { last = command; lastRun = run; lastAt = SystemClock.elapsedRealtime(); asked = null }

    /** Half a request was clear, so ask for the other half instead of giving up. */
    private fun ask(context: Context, topic: Topic, shown: String) {
        synchronized(this) { asked = topic; askedAt = SystemClock.elapsedRealtime() }
        note(shown, topic.question, true, work = false)
        if (!uiVisible) ScreenService.instance?.say(topic.question)
        beep(ToneGenerator.TONE_PROP_BEEP)
        Speaker.say(context, topic.question)
        arm(ANSWER_MS)
    }

    private fun fail(context: Context, shown: String, message: String, talk: Boolean = false) {
        synchronized(this) { armedUntil = 0; if (message == NOT_UNDERSTOOD) { missed = shown; missedAt = SystemClock.elapsedRealtime() } }
        missedAgain()
        note(shown, message, false)
        if (!uiVisible) ScreenService.instance?.say("\"$shown\"\n$message")
        beep(ToneGenerator.TONE_PROP_NACK)
        Speaker.say(context, message)
        if (talk) listenOn(context)
    }

    /** Runs the steps in order and stops at the first that fails: the rest was meant for another screen. */
    private fun runLocal(context: Context, steps: List<LocalTask>, shown: String, talk: Boolean = false, called: Boolean = true,
        /** Set when a lesson or a question decided, not the rules. */
        means: String? = null, said: String = SecondPass.request(shown), because: Because = Because(Why.RULE)) {
        synchronized(this) { armedUntil = 0 }
        next()
        val commands = steps.filterIsInstance<LocalTask.Device>().map { it.command }
        if (commands.any { it.needsConfirmation }) {
            if (commands.size == steps.size) { askConfirmation(commands, shown); Speaker.say(context, "Emin misin? Ekrandan onayla.") } else fail(context, shown, "Kapatmayı ayrı söylemelisin")
            return
        }
        val actions = DeviceActions(context.applicationContext)
        worker.execute {
            val done = mutableListOf<String>()
            var ok = true
            for (step in steps) {
                val result = when {
                    step is LocalTask.Device -> actions.execute(step.command)
                        // The next step needs the app that was just opened.
                        .also { if (steps.size > 1 && step.command.action == Action.OPEN_APP) Thread.sleep(1500) }
                    step is LocalTask.Go -> Places.go(context.applicationContext, step.place)
                    step is LocalTask.Open -> Use.open(context.applicationContext, step.use)
                    step is LocalTask.Dial -> dial(context.applicationContext, step)
                    step is LocalTask.Run -> CatalogActions(context.applicationContext).run(step.id)
                    else -> ScreenService.instance?.runTask(step) ?: ActionResult(false, "Ekran kontrolü kapalı. soriX-AAG'de parmak simgesinden aç.")
                }
                done += result.message
                ok = result.ok
                if (!ok) break
            }
            if (!ok && !called && FollowUp.failsSilently(steps)) return@execute
            val only = steps.singleOrNull().takeIf { ok }
            remember((only as? LocalTask.Device)?.command, (only as? LocalTask.Run)?.id)
            val message = done.joinToString(", ") + learn(context, said, means, steps, ok)
            note(shown, message, ok, steps, because = because)
            if (ok) trail(context, steps)
            // Numbers explain themselves, and the message would cover some of them.
            if (!uiVisible && !(ok && steps.last() is LocalTask.Numbers)) ScreenService.instance?.say(message)
            beep(if (ok) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK)
            Speaker.say(context, message)
            if (talk) listenOn(context)
        }
    }

    /** The number is only shown. Calling somebody is always the user's own tap. */
    private fun dial(context: Context, to: LocalTask.Dial): ActionResult {
        val from = ScreenService.instance ?: context.takeIf { uiVisible } ?: return ActionResult(false, "Ekran kontrolü kapalı. soriX-AAG'de parmak simgesinden aç.")
        return try {
            from.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", to.number, null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult(true, "${to.name} hazır, aramak için yeşil düğmeye bas")
        } catch (_: android.content.ActivityNotFoundException) { ActionResult(false, "Bu telefonda arama uygulaması yok") }
    }

    /** [talk] when it was spoken. A typed command must not open the microphone. */
    fun submit(context: Context, text: String, shown: String = text, talk: Boolean = false) {
        synchronized(this) { armedUntil = 0; heardSyllables = "" }
        next()
        if (answered(context, text, talk)) return
        if (CommandParser.fold(text) in CANCEL) { confirm(context, false); return }
        if (fromNotes(context, text, shown, talk)) return
        val meaning = understand(if (talk) text else Understanding.typed(text))
        if (ended(context, text, meaning, talk)) return
        val commands = meaning.steps.filterIsInstance<LocalTask.Device>().map { it.command }.takeIf { it.size == meaning.steps.size }.orEmpty()
        if (meaning.steps.isNotEmpty() && brain(context).doubtful(text) && FollowUp.allows(meaning.steps)) { question(context, text, text, meaning.steps); return }
        if (meaning.steps.isEmpty() && meaning.ask == null) brain(context).near(text)?.let { l ->
            Brain.steps(l.means).takeIf { it.isNotEmpty() }?.let { question(context, text, l.means, it); return }
        }
        if (Places.named(text, meaning.steps) && !Conversation.available(context)) { think(context, text, false, talk = talk) { runLocal(context, meaning.steps, shown, talk) }; return }
        unknownApp(meaning.steps)?.takeIf { !Conversation.available(context) }?.let { app -> think(context, text, false, app, talk) { fail(context, shown, noApp(app), talk) }; return }
        if (commands.isEmpty() && meaning.steps.isNotEmpty()) { runLocal(context, meaning.steps, shown, talk); return }
        if (meaning.ask != null && !Conversation.available(context)) { ask(context, meaning.ask, shown); return }
        if (commands.isEmpty() && Conversation.available(context)) {
            Conversation.start(context, text = text)
            return
        }
        if (commands.isEmpty()) {
            val app = Understanding.appNamed(text)
            if (app != null) runLocal(context, listOf(app), shown, talk)
            else think(context, text, false, talk = talk) { fail(context, shown, NOT_UNDERSTOOD, talk) }
            return
        }
        if (commands.any { it.needsConfirmation }) {
            askConfirmation(commands, shown)
            Speaker.say(context, "Emin misin? Ekrandan onayla.")
            return
        }
        run(context, commands, shown, talk = talk)
    }

    private fun askConfirmation(commands: List<Command>, shown: String) {
        synchronized(this) {
            pending = commands
            pendingText = shown
            pendingUntil = SystemClock.elapsedRealtime() + CONFIRM_MS
        }
        beep(ToneGenerator.TONE_PROP_BEEP2)
        publish()
        main.postDelayed({ publish() }, CONFIRM_MS + 50)
    }

    /** A command requested by Gemini. Same fixed list and same confirmation rules as spoken ones. */
    fun runForChat(context: Context, text: String, done: (Boolean, String) -> Unit) {
        val commands = CommandParser.parse(text)
        when {
            commands.isEmpty() -> done(false, "Bu komutu tanımıyorum: $text")
            commands.any { it.needsConfirmation } -> {
                ScreenService.instance?.let { service ->
                    // Another app may be in front, so our own confirmation card could go unseen.
                    worker.execute {
                        if (service.confirm("\"$text\" yapılsın mı?") { Conversation.active }) run(context, commands, text, done)
                        else done(false, "Kullanıcı onaylamadı")
                    }
                    return
                }
                askConfirmation(commands, text)
                done(false, "Henüz yapılmadı, ekranda kullanıcının onayı bekleniyor")
            }
            else -> run(context, commands, text, done)
        }
    }

    fun confirm(context: Context, accept: Boolean) {
        val (commands, text) = synchronized(this) {
            val live = SystemClock.elapsedRealtime() < pendingUntil
            val result = (if (live) pending else emptyList()) to pendingText
            pending = emptyList()
            result
        }
        publish()
        if (commands.isEmpty()) return
        if (accept) run(context, commands, text) else add(text, "İptal edildi", true)
    }

    /** The user said "asistan dur" during a conversation. */
    fun onStopWord() {
        Speaker.stop()
        Conversation.stop()
        add("Asistan, dur", "Durduruldu", true)
        beep(ToneGenerator.TONE_PROP_ACK)
    }

    fun checkRoot() {
        worker.execute {
            val granted = RootShell.granted()
            synchronized(this) { root = if (granted) "granted" else "denied" }
            publish()
        }
    }

    private fun run(
        context: Context, commands: List<Command>, shown: String, done: ((Boolean, String) -> Unit)? = null, talk: Boolean = false
    ) {
        val actions = DeviceActions(context.applicationContext)
        worker.execute {
            val results = commands.map { actions.execute(it) }
            val ok = results.all { it.ok }
            if (done == null) remember(commands.singleOrNull()?.takeIf { ok })
            val message = results.joinToString(", ") { it.message } + if (done == null) learn(context, SecondPass.request(shown), null, commands.map { LocalTask.Device(it) }, ok) else ""
            note(shown, message, ok, because = Because(Why.RULE))
            if (done == null && ok) trail(context, commands.map { LocalTask.Device(it) })
            // In a conversation the model says the result, a beep would talk over it.
            if (done != null) done(ok, message)
            else {
                beep(if (ok) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK)
                Speaker.say(context, message)
                if (talk) listenOn(context)
            }
        }
    }

    fun add(text: String, reply: String, ok: Boolean) {
        synchronized(this) {
            log.addFirst(mapOf("text" to text, "reply" to reply, "ok" to ok, "time" to System.currentTimeMillis(), "syllables" to heardSyllables))
            heardSyllables = ""
            while (log.size > MAX_LOG) log.removeLast()
        }
        publish()
    }

    /** The user has to look at the phone. */
    fun alert() = beep(ToneGenerator.TONE_PROP_BEEP2)

    private fun beep(tone: Int) {
        try {
            val generator = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            generator.startTone(tone, 200)
            main.postDelayed({ generator.release() }, 400)
        } catch (_: RuntimeException) {
            // No free audio track. The on-screen log still shows the result.
        }
    }
}
