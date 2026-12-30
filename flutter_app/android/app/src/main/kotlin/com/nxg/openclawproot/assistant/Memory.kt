package com.nxg.openclawproot.assistant

import org.json.JSONArray
import java.io.File

/**
 * Short facts the user asked the assistant to remember. Kept in one private file that is not
 * part of any backup. The user sees every note in the app and can delete it there.
 */
class Memory(private val file: File) {
    companion object {
        const val MAX_NOTES = 50
        const val MAX_LENGTH = 200
        /** Long numbers are card, identity, account or phone numbers more often than not. */
        private val longNumber = Regex("(?:\\d[ .-]?){7,}")
        private val date = Regex("\\b(\\d{1,2}[./-]\\d{1,2}[./-]\\d{4}|\\d{4}-\\d{1,2}-\\d{1,2})\\b")

        /** Whether this may not be written down. */
        fun secret(text: String) = ScreenRules.secretField(text) || longNumber.containsMatchIn(date.replace(text, "x"))

        private val full = ActionResult(false, "Hafıza dosyasına yazılamadı, telefonda yer kalmamış olabilir")
    }

    private var cache: List<String>? = null

    @Synchronized
    fun all(): List<String> = cache ?: try {
        if (!file.exists()) emptyList()
        else JSONArray(file.readText()).let { a -> (0 until a.length()).map(a::getString) }
    } catch (_: Exception) {
        // Keep the unreadable file for a look, and start again instead of failing every time.
        file.renameTo(File(file.parentFile, file.name + ".bozuk"))
        emptyList()
    }.also { cache = it }

    @Synchronized
    fun add(text: String): ActionResult {
        val note = text.replace(Regex("\\s+"), " ").trim()
        val notes = all()
        return when {
            note.isEmpty() -> ActionResult(false, "Kaydedilecek bir şey yok")
            note.length > MAX_LENGTH -> ActionResult(false, "Not çok uzun, tek kısa cümle olmalı")
            secret(note) ->
                ActionResult(false, "Şifre, kart, kimlik ve telefon numarası gibi bilgileri hafızaya yazmam")
            notes.any { CommandParser.fold(it) == CommandParser.fold(note) } -> ActionResult(true, "Bu zaten hafızada")
            notes.size >= MAX_NOTES -> ActionResult(false, "Hafıza dolu, önce eski bir not silinmeli")
            else -> if (save(notes + note)) ActionResult(true, "Hafızaya yazıldı: $note") else full
        }
    }

    /** [expected] protects against deleting another note after the list has changed. */
    @Synchronized
    fun remove(no: Int, expected: String? = null): ActionResult {
        val notes = all()
        val note = notes.getOrNull(no - 1) ?: return ActionResult(false, "Hafızada $no numaralı not yok")
        if (expected != null && expected != note) return ActionResult(false, "Liste değişmiş, yeniden dene")
        return if (save(notes.filterIndexed { i, _ -> i != no - 1 })) ActionResult(true, "Hafızadan silindi: $note") else full
    }

    /** For the model, whose numbers are from the start of the conversation. */
    @Synchronized
    fun remove(note: String): ActionResult = remove(all().indexOf(note) + 1, note)

    fun describe(): String = all().mapIndexed { i, note -> "${i + 1}. $note" }.joinToString("\n")

    private fun save(notes: List<String>): Boolean = try {
        // Write next to it first: a dead battery must not leave half a file.
        val part = File(file.parentFile, file.name + ".yeni")
        part.writeText(JSONArray(notes).toString())
        java.nio.file.Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        cache = notes
        true
    } catch (_: java.io.IOException) {
        false
    }
}
