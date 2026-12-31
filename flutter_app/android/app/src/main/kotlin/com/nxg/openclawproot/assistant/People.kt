package com.nxg.openclawproot.assistant

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import android.provider.ContactsContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Looks up a name when the user wants to call somebody. Nothing of the contacts is written down. */
object People {
    private val CALL = setOf("ara", "arat", "arayalim", "arayayim", "arayacagim", "ariyorum")
    private const val SOUND = 0.72

    /** "Annemi ara" gives "annemi", everything else null. */
    fun wanted(said: String): String? {
        val w = CommandParser.fold(said).split(" ").filter { it.isNotEmpty() && it !in setOf("bir", "hemen", "lutfen", "telefonla", "telefondan") }
        if (w.size !in 2..4 || w.last() !in CALL || w.any { it.startsWith("internet") || it == "ayarlarda" }) return null
        return w.dropLast(1).joinToString(" ")
    }

    /** The one contact of that name. Null when there is none, or when it could be several people. */
    fun match(name: String, people: List<Pair<String, String>>): Pair<String, String>? {
        val labels = people.map { it.first }.distinct()
        val hits = LocalParser.match(name, labels)
        val label = if (hits.size == 1) labels[hits[0]] else if (hits.isNotEmpty()) return null
            else labels.map { it to SecondPass.alike(name, it) }.filter { it.second >= SOUND }.maxByOrNull { it.second }?.first ?: return null
        return people.first { it.first == label }
    }

    fun find(context: Context, name: String): Pair<String, String>? {
        if (!Access.may(context, Source.CONTACTS)) return null
        val people = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
            while (c.moveToNext()) { val n = c.getString(0); val t = c.getString(1); if (!n.isNullOrBlank() && !t.isNullOrBlank()) people += n to t }
        }
        return match(name, people)
    }
}

/** Reads the calendar aloud when asked. */
object Agenda {
    private val WHAT = Regex("(takvim|randevu|program|etkinlik|toplanti|isim|islerim).*")

    /** 0 for today, 1 for tomorrow, null when the sentence asks something else. */
    fun day(said: String): Int? {
        val w = CommandParser.fold(said).split(" ")
        if (w.size > 6 || w.none(WHAT::matches) || w.none { it == "ne" || it == "neler" || it == "var" || it == "oku" || it == "soyle" }) return null
        if ("isim" in w && "var" !in w || w.last() in setOf("ac", "ekle", "kur")) return null
        return if ("yarin" in w) 1 else if ("bugun" in w || w.any { it.startsWith("takvim") }) 0 else null
    }

    fun answer(context: Context, said: String): String? {
        val day = day(said) ?: return null
        val name = if (day == 0) "Bugün" else "Yarın"
        if (!Access.may(context, Source.CALENDAR)) return "Takvimini okuma iznim yok. Ayarlarda \"Neleri görebilir\" bölümünden verebilirsin."
        val zone = ZoneId.systemDefault()
        val date = LocalDate.now(zone).plusDays(day.toLong())
        val begin = date.atStartOfDay(zone).toInstant().toEpochMilli(); val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, begin); ContentUris.appendId(it, end - 1) }.build()
        val found = mutableListOf<String>()
        context.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY), null, null, CalendarContract.Instances.BEGIN)?.use { c ->
            while (c.moveToNext()) {
                val title = c.getString(0).orEmpty().ifBlank { "adsız etkinlik" }
                found += if (c.getInt(2) == 1) title else Instant.ofEpochMilli(c.getLong(1)).atZone(zone).let { "%02d.%02d".format(it.hour, it.minute) } + " $title"
            }
        }
        return if (found.isEmpty()) "$name takvimin boş" else "$name ${found.size} şey var: " + found.take(5).joinToString(", ")
    }
}
