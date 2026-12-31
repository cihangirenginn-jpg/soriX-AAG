package com.nxg.openclawproot.assistant

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.util.Log
import java.util.Locale
import kotlin.math.ln

/** A row or a page of the phone's own settings. [key] is the row that Android shall point at. */
class Place(val title: String, val page: String, val activity: String, val key: String?, val hints: String = "") {
    val name get() = if (title == page) title else "$title$IN$page"

    companion object { const val IN = " › " }
}

/** A page that may be opened from outside, as the settings app describes it. */
class Page(val label: String, val activity: String, val fragment: String?)
/** One list of rows. Its title is what connects it to a [Page]. */
class Sheet(val name: String, val title: String?, val rows: List<Row>)
class Row(val tag: String, val title: String, val key: String?, val fragment: String?, val hints: String?)

/** Something to choose from. [means] is what is learned when the user chooses it. */
class Choice(val shown: String, val means: String, val steps: List<LocalTask>)

/**
 * What the phone has to offer, read from the phone itself: nobody wrote this list, so it also has
 * what we never thought of, in the language of the phone. Finding something here only ever opens a
 * page. Nothing is switched.
 */
object Places {
    private const val TAG = "Places"
    private const val APP = "com.android.settings"
    /** How a lesson names a place. Nobody says this, so it is never mistaken for a sentence. */
    private const val MARK = "ayar: "
    /** Enough to offer it, enough when a command already sounded alike, and enough to open it without a question. */
    const val PERHAPS = 0.4
    private const val RATHER = 0.5
    const val SURE = 0.8
    private const val AHEAD = 0.1
    private const val WHOLE = 0.85
    /** An idea of the language model this sure needs no other answers beside it. */
    private const val IDEA = 0.9
    const val MOST = 3
    /** A name heard with a slip or two: "malisk" for Magisk. */
    private const val SOUND = 0.6

    /** Pages that need to be told what to show, and would open empty. */
    private val needy = Regex("Details|AppActivity|Picker|Editor|Forget|PrintJob|AccessibilityEdit|PublicVolume|CreateShortcut|Mobile(Data|Network)(Usage)?ListActivity|UsageAccessSettings|License")
    private val foreign = Regex("financed|enterprise|setup|feature_flags|testing|wifi_api|_details|channel_|emergency_gesture_|top_level")
    private val LABEL = 3..48

    private val filler = setOf("istiyorum", "istiyom", "olsun", "olmasin", "nasil", "bir", "bu", "su", "cok", "ne", "kac", "kim", "mi", "mu", "icin", "ile", "ve", "bakalim", "bakacagim",
        "nerede", "ac", "acar", "kapat", "goster", "degistir", "degistirmek", "ayarla", "ayar", "ayari", "ayarlari", "ayarlarina", "ayarlarini", "ayarina", "gir", "ver", "koy", "yap",
        "bana", "benim", "telefon", "telefonu", "telefonun", "telefondan", "hangi", "daha", "biraz", "var", "yok", "hic", "her", "yeni", "gibi", "kadar", "zaman")

    /** Joins the lists to the pages. A list without a page of its own is reached through the row that leads to it. */
    fun build(pages: List<Page>, sheets: List<Sheet>): List<Place> {
        val open = LinkedHashMap<String, Page>()
        val byFragment = HashMap<String, Page>()
        for (p in pages) if (p.activity.startsWith("$APP.Settings$") && !needy.containsMatchIn(p.activity)) {
            open.putIfAbsent(key(p.label), p)
            p.fragment?.let { byFragment.putIfAbsent(it, p) }
        }
        val out = LinkedHashMap<String, Place>()
        fun add(p: Place) {
            val id = key(p.title) + "/" + key(p.page)
            val old = out[id]
            if (old == null) out[id] = p
            else if (p.hints.isNotBlank() && p.hints !in old.hints) out[id] = Place(old.title, old.page, old.activity, old.key, (old.hints + " " + p.hints).trim())
        }
        for (p in open.values) add(Place(p.label, p.label, p.activity, null))
        val usable = sheets.filter { !foreign.containsMatchIn(it.name) }
        fun rows(s: Sheet) = s.rows.filter { !it.tag.endsWith("Category") && !it.tag.endsWith("FooterPreference") && label(it.title) }
        val inside = HashMap<String, Place>()
        for (s in usable) {
            val home = s.title?.let { open[key(it)] }
            for (r in rows(s)) {
                val own = byFragment[r.fragment] ?: open[key(r.title)]
                if (own != null) add(Place(own.label, own.label, own.activity, null, (r.hints.orEmpty() + " " + r.title).trim()))
                else if (home != null) Place(r.title, s.title!!, home.activity, r.key, r.hints.orEmpty()).let { add(it); inside.putIfAbsent(key(r.title), it) }
            }
        }
        for (s in usable) if (s.title != null && key(s.title) !in open) inside[key(s.title)]?.let { way ->
            for (r in rows(s)) add(Place(r.title, s.title, way.activity, way.key, r.hints.orEmpty()))
        }
        return out.values.toList()
    }

    private fun label(s: String) = s.length in LABEL && s.none { it in "%<\n" } && s.last() !in ".:?…"
    private fun key(s: String) = CommandParser.fold(s)

    /** [exact]: how much of the title was said. */
    class Hit(val place: Place, val score: Double, val exact: Double)

    /** All places in a form that can be searched quickly. */
    class Index(val places: List<Place>) {
        private class Entry(val place: Place) {
            val title = words(place.title); val hints = words(place.hints); val page = words(place.page)
            val main = title.filter { it !in filler }.ifEmpty { title }
        }
        private val entries = places.map(::Entry)
        private val often = HashMap<String, Int>().also { n -> for (e in entries) for (w in (e.title + e.hints).toSet()) n.merge(w.take(5), 1, Int::plus) }

        /** A rare word says more about what is meant than one that is everywhere. */
        private fun weight(w: String) = ln(1 + entries.size / (1.0 + (often[w.take(5)] ?: 0)))

        /** The best places, best first, every title once. 1 when the sentence is the title. */
        fun find(said: String, count: Int = MOST): List<Hit> {
            val asked = words(said).filter { it !in filler }
            if (asked.isEmpty()) return emptyList()
            val all = asked.sumOf(::weight)
            fun hit(e: Entry): Hit? {
                val covered = asked.sumOf { w ->
                    weight(w) * maxOf(e.title.maxOfOrNull { alike(w, it) } ?: 0.0, 0.75 * (e.hints.maxOfOrNull { alike(w, it) } ?: 0.0), 0.45 * (e.page.maxOfOrNull { alike(w, it) } ?: 0.0))
                } / all
                if (covered == 0.0) return null
                val exact = e.main.sumOf { t -> weight(t) * asked.maxOf { alike(it, t) } } / e.main.sumOf(::weight)
                return Hit(e.place, 0.65 * covered + 0.35 * exact, exact)
            }
            return entries.mapNotNull(::hit).sortedByDescending { it.score }.distinctBy { key(it.place.title) }.take(count)
        }

        fun named(name: String): Place? = places.firstOrNull { it.name == name }
    }

    private val SOFT = setOf("kg", "pb", "td")
    private fun words(s: String) = ScreenRules.words(s).filter { it.length > 1 }

    /** How much of a word is the other one: Turkish adds its endings behind. */
    private fun alike(said: String, own: String): Double {
        if (said == own) return 1.0
        val same = said.commonPrefixWith(own).length
        if (same < 3 || same < own.length - 2 && same < 5 || said.length - same > 6) return 0.0
        // "Konuşmak" is not "konum". The last letter may only soften: "renk", "rengini".
        if (same < own.length && same < 5 && said.length - same > 2 && !(same == own.length - 1 && "" + own[same] + (said.getOrNull(same) ?: ' ') in SOFT)) return 0.0
        return if (same >= own.length - 2) same / maxOf(own.length, same + 1).toDouble() * 0.95 else same / own.length.toDouble() * 0.8
    }

    /** "Geliştirici ayarlarına gir" was only understood as "open the settings", and a page of them was named. */
    fun named(said: String, steps: List<LocalTask>) =
        (steps.singleOrNull() as? LocalTask.Device)?.command?.let { it.action == Action.OPEN_APP && it.app == APP } == true && words(said).any { it !in filler && !it.startsWith("ayar") && !it.startsWith("uygulama") && Understanding.bare(it) == null }

    fun choice(p: Place) = Choice(p.name, MARK + p.name, listOf(LocalTask.Go(p.name)))

    /** The steps of a lesson that names a place, or null when it is an ordinary sentence. */
    fun lesson(means: String): List<LocalTask>? = if (means.startsWith(MARK)) listOf(LocalTask.Go(means.removePrefix(MARK).trim())) else null

    /** The app whose name sounds like [name], when no other one does. */
    fun app(name: String, labels: List<String>): String? {
        val best = labels.distinct().map { it to SecondPass.alike(name, it) }.sortedByDescending { it.second }
        val first = best.firstOrNull()?.takeIf { it.second >= SOUND } ?: return null
        return first.first.takeIf { best.size < 2 || first.second - best[1].second >= AHEAD }
    }

    /** Opened without asking: the whole title was said, and no other one is close. "Duvar kağıdını değiştir" is not "Duvar kağıdını karart". */
    fun clear(hits: List<Hit>): Place? = hits.firstOrNull()?.takeIf { it.score >= SURE && it.exact >= WHOLE && (hits.size < 2 || it.score - hits[1].score >= AHEAD) }?.place

    /**
     * What to offer. [idea] comes from the language model and is null when it has none. [heard]: some
     * command already sounded alike, so only something better may take its place. [more]: things whose
     * result fits what was said, see [Reason.Thought.fitting].
     */
    fun offer(idea: Reason.Idea?, does: Choice?, hits: List<Hit>, heard: Boolean, more: List<Choice> = emptyList()): List<Choice> {
        // It is sure that nothing was wanted. Only a title said out loud is stronger.
        val nothing = idea != null && idea.words.isEmpty() && idea.sure >= Reason.SURER
        val least = if (nothing) SURE else if (heard) RATHER else PERHAPS
        val found = hits.filter { it.score >= least }.map { choice(it.place) }
        val own = does?.takeIf { idea != null && idea.sure >= if (heard) Reason.SURER else Reason.SURE }
        val strong = hits.filter { it.score >= maxOf(least, RATHER) }.take(MOST - 1).map { choice(it.place) }
        return when {
            own == null && more.isEmpty() -> found
            own == null -> strong + more + found.drop(strong.size)
            idea!!.sure >= IDEA -> listOf(own)
            idea.sure >= Reason.SURER -> listOf(own) + strong.take(1) + more + found.drop(strong.take(1).size)
            more.isEmpty() -> (if (found.size < MOST) found else found.take(MOST - 1)) + own
            else -> strong + own + more + found.drop(strong.size)
        }.distinctBy { it.steps }.take(MOST)
    }

    private val last = Regex("(numara|numarali|numarayi|olan|olani|secenek|lutfen)")

    /** Which one was meant: "iki", "ikincisi", or the name itself. */
    fun pick(said: String, choices: List<Choice>): Choice? {
        val w = CommandParser.fold(said).split(" ").filter { it.isNotEmpty() && !last.matches(it) }
        if (w.isEmpty()) return null
        // This is how a short "üç" is often written down.
        if (choices.size == 3 && w.singleOrNull() in setOf("ac", "us", "ucu", "uc")) return choices[2]
        LocalParser.number(w.map { if (it.endsWith("ncisi") || it.endsWith("ncusu")) it.dropLast(2) else it })?.let { return choices.getOrNull(it - 1) }
        return choices.map { c -> c to maxOf(SecondPass.alike(said, c.shown), SecondPass.alike(said, c.shown.substringBefore(Place.IN))) }
            .filter { it.second >= SURE }.maxByOrNull { it.second }?.first
    }

    fun question(choices: List<Choice>) = "Hangisi? " + choices.mapIndexed { i, c -> "${NUMBERS[i]}: ${c.shown.replace(Place.IN, ", ")}" }.joinToString(". ") + "."
    fun list(choices: List<Choice>) = choices.mapIndexed { i, c -> "${i + 1}  ${c.shown}" }.joinToString("\n")
    private val NUMBERS = listOf("Bir", "İki", "Üç")

    // From here on it needs the phone.

    private var index: Index? = null
    private var made = ""

    /** Reading takes a moment, so never on the main thread. Read again after an update or in another language. */
    @Synchronized
    fun of(context: Context): Index {
        val pm = context.packageManager
        try {
            val now = "${pm.getPackageInfo(APP, 0).lastUpdateTime} ${context.resources.configuration.locales}"
            index?.takeIf { made == now }?.let { return it }
            val began = System.nanoTime()
            val res = pm.getResourcesForApplication(APP)
            return Index(build(pages(pm, res), sheets(res))).also {
                index = it; made = now
                Log.i(TAG, "${it.places.size} places in ${(System.nanoTime() - began) / 1_000_000} ms")
            }
        } catch (e: Exception) {
            // Another phone may hide its settings from us. Everything else still works.
            Log.w(TAG, "cannot read the settings", e)
            return index ?: Index(emptyList())
        }
    }

    private fun pages(pm: PackageManager, res: Resources): List<Page> =
        pm.getPackageInfo(APP, PackageManager.GET_ACTIVITIES or PackageManager.GET_META_DATA).activities.orEmpty()
            .filter { it.exported && it.permission == null && it.labelRes != 0 }
            .mapNotNull { a -> text(res, a.labelRes)?.let { Page(it, a.name, a.metaData?.getString("$APP.FRAGMENT_CLASS")) } }

    private fun text(res: Resources, id: Int): String? = try { res.getText(id).toString().trim().ifEmpty { null } } catch (_: Resources.NotFoundException) { null }

    private fun sheets(res: Resources): List<Sheet> {
        val out = mutableListOf<Sheet>()
        fun type(id: Int) = try { res.getResourceTypeName(id) } catch (_: Resources.NotFoundException) { null }
        val base = (1..0x3f).map { 0x7f000000 or (it shl 16) }.firstOrNull { type(it) == "xml" } ?: return out
        var id = base
        while (type(id) != null) {
            try { sheet(res, id)?.let(out::add) } catch (e: Exception) { Log.w(TAG, "cannot read a list", e) }
            id++
        }
        return out
    }

    private fun sheet(res: Resources, id: Int): Sheet? = res.getXml(id).use { x ->
        fun value(name: String): String? {
            for (i in 0 until x.attributeCount) if (x.getAttributeName(i) == name) {
                val ref = x.getAttributeResourceValue(i, 0)
                return if (ref != 0) text(res, ref) else x.getAttributeValue(i)
            }
            return null
        }
        var title: String? = null
        var root = false
        val rows = mutableListOf<Row>()
        while (true) when (x.next()) {
            org.xmlpull.v1.XmlPullParser.END_DOCUMENT -> break
            org.xmlpull.v1.XmlPullParser.START_TAG -> {
                if (!root) { if (x.name != "PreferenceScreen") return null; root = true; title = value("title") }
                else value("title")?.let { rows += Row(x.name.substringAfterLast('.'), it, value("key"), value("fragment"), value("keywords")) }
            }
        }
        Sheet(res.getResourceEntryName(id), title, rows)
    }

    /** Names of the apps that may be opened. */
    fun apps(context: Context): List<String> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }.filterNot { ScreenRules.blockedApp(it.second, it.first) }.map { it.first }
    }

    fun go(context: Context, name: String): ActionResult {
        val place = of(context).named(name) ?: return ActionResult(false, "\"$name\" bu telefonda artık yok")
        val from = ScreenService.instance ?: context.takeIf { AssistantEngine.uiVisible } ?: return ActionResult(false, "Ekran kontrolü kapalı. soriX-AAG'de parmak simgesinden aç.")
        val intent = Intent(Intent.ACTION_MAIN).setComponent(ComponentName(APP, place.activity)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        // The settings scroll to this row and light it up.
        place.key?.let { intent.putExtra(":settings:fragment_args_key", it) }
        return try {
            from.startActivity(intent)
            ActionResult(true, if (place.title == place.page) "${place.title} açıldı" else "${place.page} açılıyor, \"${place.title}\" burada olmalı")
        } catch (_: ActivityNotFoundException) { ActionResult(false, "Bu sayfa bu telefonda açılamıyor") } catch (_: SecurityException) { ActionResult(false, "Bu sayfayı açmama izin yok") }
    }
}
