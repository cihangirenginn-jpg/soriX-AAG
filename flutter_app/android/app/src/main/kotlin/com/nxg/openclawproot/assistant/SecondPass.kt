package com.nxg.openclawproot.assistant

import android.content.Context
import java.util.concurrent.FutureTask
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Listens again to a sentence the closed command list did not cover: with every word the model
 * knows, for writing, with only the words on the screen, for touching, and with the sentences of
 * the catalog. All at the same time, so it takes as long as the slowest.
 */
object SecondPass {
    /** Below this the words on the screen were only the least wrong choice. */
    private const val MIN_CONFIDENCE = 0.6

    private const val ALIKE = 0.65
    private const val WITNESS = 0.75
    private const val PERHAPS = 0.4
    private const val SAME = 0.85
    private const val MOST_GAIN = 30.0
    /** For [bySound]: how alike, how far ahead of the next command, and how well a second hearing agrees. */
    private val DO = Triple(0.8, 0.05, 0.5)
    private val ASK = Triple(0.7, 0.03, 0.4)
    private const val MOST_TALK = 1.4

    /** 1 for the same letters, 0 for nothing in common. */
    fun alike(a: String, b: String): Double {
        val x = CommandParser.fold(a).replace(" ", ""); val y = CommandParser.fold(b).replace(" ", "")
        if (x.isEmpty() || y.isEmpty()) return 0.0
        var row = IntArray(y.length + 1) { it }
        for (i in x.indices) {
            val next = IntArray(y.length + 1); next[0] = i + 1
            for (j in y.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (x[i] == y[j]) 0 else 1)
            row = next
        }
        return 1.0 - row[y.length].toDouble() / maxOf(x.length, y.length)
    }

    class Heard(val free: String, val screen: String, val sure: Boolean, val catalog: String = "", val catalogSure: Boolean = false,
        /** The live recogniser was sure. It has got used to the room, which a fresh one has not. */
        val certain: Boolean = false, val live: String = "",
        /** The same sound by a recogniser that chooses among syllables, not words. */
        val syllables: String = "",
        /** By a recogniser that knows nothing but the titles on the screen. Good with one short word, but it always finds one. */
        val titles: String = "", val titlesSure: Boolean = false,
        /** [free] was written by [Ear], which is right far more often than all the others. */
        val clear: Boolean = false) {
        /** Two hearings of the same sentence of ours. For somebody who called us that is enough. */
        val agreed get() = catalogSure && request(catalog).let { it == request(live) && it in Catalog.spokenSet && (!clear || alike(request(free), it) >= PERHAPS) }
    }

    /** The name, the short commands and the sentences of the catalog: what is listened for all day. */
    val expected: String by lazy { JSONArray((Catalog.spoken + CommandParser.grammar + LocalParser.vocabulary).distinct() + "[unk]").toString() }

    /**
     * The same sound at the loudness the model was trained with. Speech from across the room is
     * quiet, and a recogniser that has only this one sentence cannot get used to that.
     */
    fun louder(pcm: ByteArray, peak: Int = 16000): ByteArray {
        val from = java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val samples = ShortArray(from.remaining()).also { from.get(it) }
        // A click must not count as the loudest sound, so leave out the top thousandth.
        val loud = samples.map { kotlin.math.abs(it.toInt()) }.sorted().getOrElse(samples.size - 1 - samples.size / 1000) { 0 }
        val gain = (peak.toDouble() / maxOf(loud, 1)).coerceIn(1.0, MOST_GAIN)
        val out = java.nio.ByteBuffer.allocate(samples.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (s in samples) out.putShort((s * gain).toInt().coerceIn(-32768, 32767).toShort())
        return out.array()
    }

    fun hear(model: Model, pcm: ByteArray, words: List<String>, live: String = "", certain: Boolean = false, titles: List<String> = emptyList()): Heard {
        // A little silence lets the recogniser finish the last word.
        val loud = louder(pcm)
        val sound = loud + ByteArray(VoiceService.RATE)
        fun <T> later(work: () -> T) = FutureTask(work).also { Thread(it).start() }
        fun closed(phrases: List<String>) = Recognizer(model, VoiceService.RATE.toFloat(), JSONArray(phrases + "[unk]").toString())
            .use { it.setWords(true); text(it, sound) }
        val open = later { Ear.hear(loud)?.let { it to true } ?: (Recognizer(model, VoiceService.RATE.toFloat()).use { text(it, sound).first } to false) }
        val catalog = later { if (certain) live to 1.0 else closed(Catalog.spoken + CommandParser.WAKE_WORD) }
        val syllables = later { closed(Syllables.grammar).first }
        val narrow = later { if (titles.isEmpty()) "" to 0.0 else closed(ScreenContext.narrow(titles)) }
        val (screen, confidence) = closed(LocalParser.vocabulary + CommandParser.grammar + LocalParser.spokenForms(words) + ScreenContext.phrases(words))
        val (known, sure) = catalog.get()
        val (free, clear) = open.get()
        return Heard(free, screen, confidence >= MIN_CONFIDENCE, known, sure >= MIN_CONFIDENCE, certain, live, request(syllables.get()),
            narrow.get().first, narrow.get().second >= MIN_CONFIDENCE, clear)
    }

    private fun text(r: Recognizer, pcm: ByteArray): Pair<String, Double> {
        val parts = mutableListOf<String>()
        var least = 1.0
        fun take(json: String) {
            val result = JSONObject(json)
            val said = result.optString("text")
            if (said.isBlank()) return
            parts += said
            least = minOf(least, VoiceService.confidence(result))
        }
        for (i in pcm.indices step 6400) {
            val piece = pcm.copyOfRange(i, minOf(i + 6400, pcm.size))
            if (r.acceptWaveForm(piece, piece.size)) take(r.result)
        }
        take(r.finalResult)
        return parts.joinToString(" ") to least
    }

    /** The words after the wake word in their own spelling, or everything when it is missing. */
    fun request(text: String): String {
        val words = text.replace("[unk]", " ").trim().split(Regex("\\s+"))
        return words.drop(words.indexOfLast { CommandParser.fold(it) == CommandParser.WAKE_WORD } + 1).joinToString(" ")
    }

    /** What was perhaps said, when nothing was understood. Good enough for a question, not for acting. */
    fun guess(heard: Heard, numbered: Boolean): Pair<String, List<LocalTask>>? {
        val free = request(heard.free)
        if (free.isEmpty() || Understanding.refuses(free)) return null
        return listOfNotNull(request(heard.catalog).takeIf { heard.catalogSure }, request(heard.screen).takeIf { heard.sure })
            .filter { it.isNotEmpty() && !Understanding.refuses(it) && alike(free, it) >= PERHAPS }
            .sortedByDescending { alike(free, it) }
            .firstNotNullOfOrNull { said -> Understanding.of(said, numbered).steps.takeIf(FollowUp::allows)?.let { said to it } }
    }

    /**
     * The command that sounds most like all hearings together, for an unclear voice that no single
     * hearing got right. True when it is clear enough to act on, false when we have to ask first.
     */
    fun bySound(heard: Heard): Pair<Syllables.Match, Boolean>? {
        // The model likes this country better than our name.
        val free = request(heard.free).removePrefix("pakistan").trim()
        if (Understanding.refuses(free) || Understanding.refuses(request(heard.catalog))) return null
        val match = Syllables.closest(request(heard.catalog), free, heard.syllables) ?: return null
        fun meets(least: Triple<Double, Double, Double>) = match.alike >= least.first && match.lead >= least.second && match.second >= least.third
        if (!meets(ASK) || !FollowUp.allows(match.steps)) return null
        // "Kapatma" must never become "kapat", so one syllable of doubt is enough to ask.
        val no = heard.syllables.substringAfterLast(' ').let { it == "ma" || it == "me" }
        // Much more was said than the command, so it was probably about something else.
        val more = free.length > match.text.length * MOST_TALK
        return match to (meets(DO) && !no && !more)
    }

    fun understand(heard: Heard, numbered: Boolean, before: Before = Before(), now: Int = 0, called: Boolean = false): Meaning {
        // Nothing to compare with: the open vocabulary often hears nothing at all in a soft voice.
        if (heard.certain && request(heard.free).isEmpty()) {
            val said = request(heard.catalog)
            return if (Understanding.refuses(said) && said !in Catalog.spokenSet) Meaning() else Understanding.of(said, numbered, before, now)
        }
        val open = Understanding.of(request(heard.free), numbered, before, now).let { m ->
            // A slip of one letter, when the sentence means nothing as it is. Never for a "no".
            // "Seneri aç" was only taken for the name of an app because nothing else fitted.
            val guessed = m.steps.singleOrNull() is LocalTask.OpenApp
            if (!heard.clear || m.steps.isNotEmpty() && !guessed || m.ask != null || Understanding.refuses(request(heard.free))) m
            else Mend.of(request(heard.free), called)?.let { Understanding.of(it, numbered, before, now) }
                ?.takeIf { it.steps.isNotEmpty() && it.steps.none { s -> s is LocalTask.OpenApp } } ?: m
        }
        val free = open.steps
        // Only the open vocabulary can write down free text.
        fun writes(steps: List<LocalTask>) = steps.any { it is LocalTask.Type || it is LocalTask.Search || it is LocalTask.Web }
        // A closed vocabulary turns "kapatma" into "kapat". Whoever says no must not get a yes.
        if (Understanding.halfRefused(request(heard.free))) return Meaning()
        if (Understanding.refuses(request(heard.free))) return open
        // The good ear heard a whole command. The closed lists always find something, and may not overrule it.
        if (heard.clear && free.any { it is LocalTask.Device && it.command.action != Action.OPEN_APP || it is LocalTask.Scroll || it is LocalTask.Alarm || it is LocalTask.Timer }) return open
        val alike = alike(request(heard.free), request(heard.catalog))
        // It also always finds something. Both hearings must sound alike, or it was only the least wrong choice.
        val trusted = heard.catalogSure && alike >= ALIKE
        // The catalog has "dokunma" but no "dokun". A clean command from the open vocabulary counts more.
        if (trusted && Understanding.refuses(request(heard.catalog)) && !Understanding.asks(request(heard.free))) return Meaning()
        // Only the open vocabulary knows names, but it often misses a command by one letter.
        val vague = free.all { it is LocalTask.OpenApp || it is LocalTask.Web || it is LocalTask.Device && it.command.app == "com.android.settings" }
        // "Bir kullanimini goster" is nobody's sentence, "pil kullanimini goster" is one of ours.
        val slip = alike >= SAME && free.all { it is LocalTask.Run } && request(heard.free) !in Catalog.spokenSet && request(heard.catalog) in Catalog.spokenSet
        if (trusted && (vague || slip)) {
            val meant = Understanding.of(request(heard.catalog), numbered, before, now)
            if (meant.steps.isNotEmpty() && meant.steps.all { it is LocalTask.Run || it is LocalTask.Web && Catalog.entries.values.any { e -> e.kind == 'W' && e.run == it.text } }) return meant
        }
        if (writes(free) || free.any { it is LocalTask.Run }) return open
        val said = if (heard.sure) Understanding.of(request(heard.screen), numbered, before, now) else Meaning()
        // Opening or switching something needs a second witness. The short list always finds something:
        // when the good ear wrote down "tarayıcıyı aç", it still offered "feneri aç".
        val acts = said.steps.any { it is LocalTask.Run || it is LocalTask.OpenApp || it is LocalTask.Device && (heard.clear || it.command.action == Action.OPEN_APP) }
        val closed = if (acts && alike(request(heard.free), request(heard.screen)) < WITNESS) Meaning() else said
        fun dictates(steps: List<LocalTask>) = steps.any { it is LocalTask.Type || it is LocalTask.Web }
        val screen = closed.steps
        // One hearing may have lost the first half: "ayarlari ac ve pile dokun".
        return if (screen.isNotEmpty() && screen.size >= free.size && !dictates(screen)) closed
            else if (free.isNotEmpty() || open.ask != null) open
            else Meaning(ask = closed.ask)
    }
}

/** Whether everything must stay on the phone. On unless the user wants Gemini. */
object LocalMode {
    private const val PREFS = "assistant_local"
    private const val ONLY = "only"

    fun on(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ONLY, true)

    fun set(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ONLY, value).commit()
        if (value) Conversation.stop()
        AssistantEngine.refreshLocal(context)
    }
}
