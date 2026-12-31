package com.nxg.openclawproot.assistant

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * What the assistant believes about its user, in sentences the user can read, approve, deny and
 * delete. Everything begins as a guess. Nothing is ever done because of a guess.
 */
class Notebook(private val file: File) {
    enum class State { GUESS, RIGHT, WRONG }
    /** [kind] is "aliskanlik" for something counted and "soz" for a sentence it may have understood at last. */
    data class Entry(
        val id: String, val kind: String, val text: String, val does: String, val state: State = State.GUESS,
        val minute: Int = -1, val days: String = "ALL", val since: Long = 0, val asked: Boolean = false,
        /** The user wants it done without being asked. */
        val alone: Boolean = false, val fading: Boolean = false, val weight: Double = 0.0
    )

    companion object {
        const val HABIT = "aliskanlik"
        const val SAID = "soz"
        private const val MOST = 60
        private val OWN = setOf(Action.BRIGHTNESS_SET, Action.VOLUME_SET, Action.BRIGHTNESS_UP, Action.BRIGHTNESS_DOWN, Action.VOLUME_UP, Action.VOLUME_DOWN)

        /** Only what is harmless and easily undone may ever be done alone: brightness, volume and switches. */
        fun harmless(does: String): Boolean = Brain.steps(does).let { steps ->
            steps.isNotEmpty() && steps.all { it is LocalTask.Device && it.command.action in OWN || it is LocalTask.Run && Catalog.entries[it.id]?.let { e -> e.kind == 'V' || e.kind == 'T' && !it.id.endsWith(".mi") } == true }
        }
    }

    private var cache: List<Entry>? = null

    @Synchronized
    fun all(): List<Entry> = cache ?: try {
        if (!file.exists()) emptyList() else JSONArray(file.readText()).let { a -> (0 until a.length()).map { read(a.getJSONObject(it)) } }
    } catch (_: JSONException) { emptyList() } catch (_: IOException) { emptyList() }.also { cache = it }

    /** What is shown: everything but what the user has denied, the best first. */
    fun shown(): List<Entry> = all().filter { it.state != State.WRONG }.sortedWith(compareByDescending<Entry> { it.state == State.RIGHT }.thenBy { it.fading }.thenByDescending { it.weight })

    /** The night has counted again. A guess that is no longer seen goes, what the user said about it stays. */
    @Synchronized
    fun habits(found: List<Habit>, now: Long) {
        val old = all().associateBy { it.id }
        val new = found.map { h ->
            val before = old[h.id]
            Entry(h.id, HABIT, h.text, h.does, before?.state ?: State.GUESS, h.minute, h.days.name, before?.since ?: now, before?.asked ?: false,
                (before?.alone ?: false) && !h.fading, h.fading, h.times * h.share)
        }
        val seen = new.mapTo(HashSet()) { it.id }
        save(new + all().filter { it.id !in seen && (it.kind != HABIT || it.state == State.WRONG || it.state == State.RIGHT) }.map { if (it.kind == HABIT && it.state == State.RIGHT) it.copy(fading = true, alone = false) else it })
    }

    /** "Bu iş bitti" may have meant [does]. */
    @Synchronized
    fun idea(said: String, does: String, shown: String, now: Long) {
        val id = "soz:" + CommandParser.fold(said)
        if (all().any { it.id == id && (it.state != State.GUESS || it.does == does) }) return
        save(all().filter { it.id != id } + Entry(id, SAID, "\"$said\" deyince \"$shown\" istemiş olabilirsin.", does, since = now, weight = 1.0))
    }

    /** The night has thought again about every open sentence: a guess it no longer makes goes. */
    @Synchronized
    fun only(said: List<String>) {
        val ids = said.mapTo(HashSet()) { "soz:" + CommandParser.fold(it) }
        save(all().filter { it.kind != SAID || it.state != State.GUESS || it.id in ids })
    }

    @Synchronized
    fun answer(id: String, right: Boolean): Entry? = change(id) { it.copy(state = if (right) State.RIGHT else State.WRONG, asked = true, alone = it.alone && right) }

    @Synchronized
    fun alone(id: String, on: Boolean): Entry? = change(id) { if (it.state == State.RIGHT && it.minute >= 0 && harmless(it.does)) it.copy(alone = on) else it }

    /** At most one question a morning: the guess with the most behind it that was never asked. */
    @Synchronized
    fun question(): Entry? = shown().firstOrNull { it.state == State.GUESS && !it.asked && !it.fading }?.also { e -> change(e.id) { it.copy(asked = true) } }

    /** Gone for good, also from the list of what was denied. It may be found again. */
    @Synchronized fun remove(id: String) = save(all().filter { it.id != id })
    @Synchronized fun clear() { cache = emptyList(); file.delete() }

    /** "Hakkımda ne biliyorsun" */
    fun answer(question: String): String? {
        if (CommandParser.fold(question) !in setOf("hakkimda ne biliyorsun", "benim hakkimda ne biliyorsun", "beni ne kadar taniyorsun", "beni taniyor musun", "aliskanliklarim neler", "aliskanliklarimi soyle", "defterinde ne var")) return null
        val known = shown().filter { it.kind == HABIT && !it.fading }
        return if (known.isEmpty()) "Seni henüz tanımıyorum. Tanıma defterinden izin verirsen yavaş yavaş öğrenirim."
            else "${known.size} şey fark ettim. " + known.take(3).joinToString(" ") { it.text }
    }

    private fun change(id: String, how: (Entry) -> Entry): Entry? {
        val now = how(all().firstOrNull { it.id == id } ?: return null)
        save(all().map { if (it.id == id) now else it })
        return now
    }

    private fun read(o: JSONObject) = Entry(o.getString("id"), o.getString("tur"), o.getString("yazi"), o.optString("is"), State.valueOf(o.getString("durum")), o.optInt("dakika", -1),
        o.optString("gunler", "ALL"), o.optLong("ilk"), o.optBoolean("soruldu"), o.optBoolean("kendi"), o.optBoolean("soluyor"), o.optDouble("agirlik", 0.0))

    private fun save(entries: List<Entry>) {
        val denied = entries.filter { it.state == State.WRONG }.takeLast(MOST)
        val kept = entries.filter { it.state != State.WRONG }.sortedByDescending { (if (it.state == State.RIGHT) 1000 else 0) + it.weight }.take(MOST)
        cache = kept + denied
        val text = JSONArray(cache!!.map { JSONObject().put("id", it.id).put("tur", it.kind).put("yazi", it.text).put("is", it.does).put("durum", it.state.name).put("dakika", it.minute)
            .put("gunler", it.days).put("ilk", it.since).put("soruldu", it.asked).put("kendi", it.alone).put("soluyor", it.fading).put("agirlik", it.weight) }).toString()
        try {
            file.parentFile?.mkdirs()
            val part = File(file.parentFile, file.name + ".yeni")
            part.writeText(text)
            java.nio.file.Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {}
    }
}
