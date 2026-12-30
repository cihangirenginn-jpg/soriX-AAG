package com.nxg.openclawproot.assistant

/** One command of resources/anlama/komutlar.txt. A switch line becomes three: on, off and "is it on". */
class CatalogEntry(val id: String, val kind: Char, val run: String, val answer: String, val phrases: List<String>)

object Catalog {
    /** Sentences for the commands made only of words the voice model has. Written by ModelTraining. */
    val spoken: List<String> by lazy {
        Catalog::class.java.getResourceAsStream("/anlama/soylenen.txt")?.bufferedReader()?.use { r -> r.readLines().filter { it.isNotBlank() } }.orEmpty()
    }
    val spokenSet by lazy { spoken.toSet() }

    val entries: Map<String, CatalogEntry> by lazy {
        val out = LinkedHashMap<String, CatalogEntry>()
        val text = Catalog::class.java.getResourceAsStream("/anlama/komutlar.txt")!!.bufferedReader().use { it.readText() }
        for (line in text.lines()) {
            if (line.isBlank() || line.startsWith("#")) continue
            // A shell command may contain | itself, so only the ends of the line are cut off.
            val first = line.split("|", limit = 3)
            val phrases = first[2].substringAfterLast('|').split(";")
            val middle = first[2].substringBeforeLast('|')
            val answer = middle.substringAfterLast('|')
            val run = middle.substringBeforeLast('|')
            val kind = first[0].single()
            fun add(id: String, r: String, a: String) { check(out.put(id, CatalogEntry(id, kind, r, a, phrases)) == null) { "twice: $id" } }
            if (kind == 'T') {
                val (on, off, get, yes) = run.split(" >> ")
                add(first[1] + ".on", on, "$answer açıldı")
                add(first[1] + ".off", off, "$answer kapatıldı")
                add(first[1] + ".mi", "$get >> $yes", answer)
            } else add(first[1], run, answer)
        }
        out
    }
}
