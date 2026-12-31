package com.nxg.openclawproot.assistant

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Something the user seems to do again and again. [text] says it in plain words, [does] is the
 * command for it, empty when there is none. [minute] is the time of the day, or -1 for "after [after]".
 */
class Habit(val id: String, val text: String, val times: Int, val share: Double, val does: String, val minute: Int, val days: Days, val fading: Boolean = false) {
    enum class Days(val label: String) { ALL("Her gün"), WORK("Hafta içi"), REST("Hafta sonu") }
}

/**
 * Finds habits by counting. The language model is deliberately not asked: it is small and could
 * make something up about a person, a count cannot. Pure Kotlin, covered by unit tests.
 */
object Habits {
    /** So many days before anything is said, and on so many of all days. */
    const val LEAST = 4
    private const val OFTEN = 0.6
    /** So much more often than at any other hour. Somebody who opens an app all day has no time for it. */
    private const val STANDS_OUT = 2.5
    /** How likely chance alone may explain it, with all hours of the day looked at. */
    private const val CHANCE = 0.01
    private const val WINDOW = 60
    /** How long after a headset or a charger something still belongs to it. */
    private const val AFTER = 5 * 60_000L
    private const val WEEKS_MS = 28 * 86_400_000L
    /** Whoever goes to bed at half past twelve still does it "in the evening". */
    private const val DAY_BEGINS = 4 * 60
    private const val LATELY = 6
    private val TRIGGER = mapOf("kulak+" to "Kulaklık takınca", "sarj+" to "Şarja takınca")

    private class At(val day: LocalDate, val minute: Int, val value: Int)

    fun find(events: List<Seen>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Habit> {
        val recent = events.filter { it.at > now - WEEKS_MS && it.at <= now }.sortedBy { it.at }
        fun at(s: Seen) = Instant.ofEpochMilli(s.at - DAY_BEGINS * 60_000L).atZone(zone).let { At(it.toLocalDate(), it.hour * 60 + it.minute, s.value) }
        val days = recent.map { at(it).day }.distinct().sorted()
        val out = mutableListOf<Habit>()
        for ((what, seen) in recent.groupBy { it.what }) {
            if (what in TRIGGER) { out += together(what, seen, recent); continue }
            val act = act(what) ?: continue
            val times = seen.map(::at)
            fun of(kind: Habit.Days) = timed(what, act, times.filter { fits(it.day, kind) }, days.filter { fits(it, kind) }, kind)
            val all = of(Habit.Days.ALL); val work = of(Habit.Days.WORK); val rest = of(Habit.Days.REST)
            // Only on working days, only at the weekend, or both the same.
            val part = listOfNotNull(work, rest).maxByOrNull { it.share }
            (if (all == null || part != null && part.share > all.share + 0.15) part else all)?.let(out::add)
        }
        return out.sortedByDescending { it.times * it.share }
    }

    private fun fits(d: LocalDate, kind: Habit.Days): Boolean {
        val rest = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
        return kind == Habit.Days.ALL || rest == (kind == Habit.Days.REST)
    }

    /** How to say it, and the command for it when [value] is the usual level. */
    private class Act(val says: String, val once: String, val does: (Int) -> String)

    private fun act(what: String): Act? = when {
        what.startsWith("app:") -> what.drop(4).let { Act("$it uygulamasını açıyorsun", "$it uygulamasını açardın") { _ -> "$it uygulamasını aç" } }
        what.startsWith("is:") -> what.drop(3).let { Act("\"$it\" diyorsun", "\"$it\" derdin") { _ -> it } }
        what == "parlak-" -> Act("parlaklığı kısıyorsun", "parlaklığı kısardın") { "parlaklığı yüzde $it yap" }
        what == "parlak+" -> Act("parlaklığı artırıyorsun", "parlaklığı artırırdın") { "parlaklığı yüzde $it yap" }
        what == "ses-" -> Act("sesi kısıyorsun", "sesi kısardın") { "sesi yüzde $it yap" }
        what == "ses+" -> Act("sesi açıyorsun", "sesi açardın") { "sesi yüzde $it yap" }
        else -> null
    }

    private fun timed(what: String, act: Act, times: List<At>, days: List<LocalDate>, kind: Habit.Days): Habit? {
        if (days.size < LEAST || times.isEmpty()) return null
        var best = emptyList<At>()
        for (begin in times.map { it.minute }.distinct()) {
            val inside = times.filter { it.minute in begin until begin + WINDOW }.distinctBy { it.day }
            if (inside.size > best.size) best = inside
        }
        val share = best.size / days.size.toDouble()
        if (best.size < LEAST) return null
        val usual = times.map { it.day to it.minute / WINDOW }.distinct().size / (24.0 * days.size)
        // Nobody sleeps through the hours that count, so the waking ones are half as busy again.
        val rare = share >= STANDS_OUT * usual && 24 * tail(best.size, days.size, (usual * 1.5).coerceIn(1e-6, 1.0)) < CHANCE
        val last = days.takeLast(LATELY)
        val lately = best.count { it.day in last }
        // It was one while it lasted: look only at the days until it stopped.
        val until = best.maxOf { it.day }
        val then = best.size / days.count { it <= until }.toDouble()
        val fading = last.size == LATELY && lately <= 1 && then >= OFTEN
        if (!rare || share < OFTEN && !fading) return null
        val minutes = best.map { it.minute }.sorted()
        val minute = ((minutes[minutes.size / 2] + 2) / 5 * 5 + DAY_BEGINS) % 1440
        val value = best.map { it.value }.filter { it >= 0 }.sorted().let { if (it.isEmpty()) 50 else (it[it.size / 2] + 2) / 5 * 5 }
        val time = "%02d.%02d".format(minute / 60, minute % 60)
        val text = if (fading) "Eskiden $time gibi ${act.once}, artık pek yapmıyorsun."
            else "${kind.label} $time gibi ${act.says}. ${sureness(best.size, share)}"
        return Habit(what, text, best.size, share, act.does(value), minute, kind, fading)
    }

    /** The probability of at least [k] hits in [n] days when each has the chance [p]. */
    private fun tail(k: Int, n: Int, p: Double): Double {
        var one = Math.pow(1 - p, n.toDouble())
        var below = 0.0
        for (i in 0 until k) { below += one; one *= (n - i) / (i + 1.0) * p / (1 - p).coerceAtLeast(1e-9) }
        return (1 - below).coerceIn(0.0, 1.0)
    }

    /** "Kulaklık takınca Müzik uygulamasını açıyorsun." */
    private fun together(what: String, seen: List<Seen>, all: List<Seen>): List<Habit> {
        // Plugged in again within minutes is the same time.
        val starts = seen.fold(mutableListOf<Seen>()) { l, s -> if (l.isEmpty() || s.at - l.last().at > AFTER) l += s; l }
        if (starts.size < LEAST) return emptyList()
        val follow = starts.flatMap { t -> all.filter { it.at in t.at + 1..t.at + AFTER && it.what !in TRIGGER && act(it.what) != null }.map { it.what }.distinct() }.groupingBy { it }.eachCount()
        val span = (all.last().at - all.first().at).coerceAtLeast(1)
        return follow.mapNotNull { (next, n) ->
            val share = n / starts.size.toDouble()
            // How often it would happen by accident in five minutes, for somebody who is awake two thirds of the day.
            val chance = all.count { it.what == next } * AFTER / (span * 0.67)
            if (n < LEAST || share < OFTEN || share < STANDS_OUT * chance) null
            else act(next)!!.let { Habit("$what>$next", "${TRIGGER[what]} ${it.says}. ${sureness(n, share)}", n, share, it.does(50), -1, Habit.Days.ALL) }
        }
    }

    fun sureness(times: Int, share: Double) = "$times kez gördüm, " + when {
        times >= 12 && share >= 0.8 -> "eminim."
        times >= 7 -> "epey eminim."
        else -> "henüz emin değilim."
    }
}
