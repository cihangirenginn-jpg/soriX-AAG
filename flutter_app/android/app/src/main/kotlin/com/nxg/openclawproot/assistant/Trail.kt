package com.nxg.openclawproot.assistant

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Something that happened. [what] is a short key such as "app:Müzik", "parlak-" or "kulak+", [value] a level in percent or -1. */
class Seen(val at: Long, val what: String, val value: Int = -1)

/** What the user allowed the assistant to notice, on this phone only. Forgets by itself after [KEEP_DAYS] days. */
class Trail(private val file: File) {
    companion object { const val KEEP_DAYS = 42; private const val DAY = 86_400_000L; private const val MOST = 40_000 }

    private var cache: MutableList<Seen>? = null

    @Synchronized
    fun all(): List<Seen> = (cache ?: read().also { cache = it }).toList()

    private fun read(): MutableList<Seen> {
        val out = mutableListOf<Seen>()
        try {
            if (file.exists()) file.forEachLine { if (it.isNotBlank()) try { JSONObject(it).let { o -> out += Seen(o.getLong("an"), o.getString("ne"), o.optInt("deger", -1)) } } catch (_: JSONException) {} }
        } catch (_: IOException) {}
        return out
    }

    private fun line(s: Seen) = JSONObject().put("an", s.at).put("ne", s.what).apply { if (s.value >= 0) put("deger", s.value) }.toString() + "\n"

    /** Whatever is already there is left out. */
    @Synchronized
    fun add(new: List<Seen>) {
        val have = all().mapTo(HashSet()) { it.at to it.what }
        val fresh = new.filter { have.add(it.at to it.what) }
        if (fresh.isEmpty()) return
        cache!! += fresh
        try { file.parentFile?.mkdirs(); file.appendText(fresh.joinToString("", transform = ::line)) } catch (_: IOException) {}
    }

    @Synchronized
    fun tidy(now: Long) {
        val keep = all().filter { it.at > now - KEEP_DAYS * DAY && it.at <= now + DAY }.sortedBy { it.at }.takeLast(MOST)
        if (keep.size != cache!!.size) rewrite(keep)
    }

    /** The user no longer wants this to be known. */
    @Synchronized fun drop(which: (String) -> Boolean) = rewrite(all().filterNot { which(it.what) })

    @Synchronized fun clear() { cache = mutableListOf(); file.delete() }

    private fun rewrite(keep: List<Seen>) {
        cache = keep.toMutableList()
        try {
            val part = File(file.parentFile, file.name + ".yeni")
            part.writeText(keep.joinToString("", transform = ::line))
            java.nio.file.Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (_: IOException) {}
    }
}
