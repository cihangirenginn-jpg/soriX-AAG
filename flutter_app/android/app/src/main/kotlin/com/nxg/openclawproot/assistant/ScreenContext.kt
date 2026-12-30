package com.nxg.openclawproot.assistant

/**
 * What the user sees gives meaning to a few bare words. With the settings in front, "güvenlik ve
 * gizlilik" is a row to tap, and nobody should have to add where it is. Pure Kotlin.
 */
object ScreenContext {
    const val SETTINGS = "com.android.settings"
    private const val SURE = 0.85
    private const val PERHAPS = 0.68
    private const val AHEAD = 0.08
    private const val PLAUSIBLE = 0.5

    /** The app in front and the titles that can be tapped. Switches are left out: a tap would flip them blindly. */
    class View(val app: String, val titles: List<String>)
    class Hit(val title: String, val sure: Boolean)

    private val ENTER = setOf("ac", "gir", "bas", "dokun", "sec", "tikla", "git", "gid", "goster", "gec")
    private val WHERE = setOf("ayarlardan", "ayarlarda", "ayarlarin", "ayarlara", "buradan", "burada", "buraya", "suradan", "surada", "ekrandan", "ekranda", "icinden", "bana", "su", "bu", "simdi")
    private val PART = setOf("dugmesine", "dugmesini", "yazisina", "kismina", "kismini", "bolumune", "bolumunu", "sayfasina", "sayfasini", "menusune", "menusunu", "secenegine", "secenegini", "icine")

    /** Only the name of the thing: "ayarlardan güvenlik ve gizlilik kısmına gir" is "güvenlik ve gizlilik". */
    fun name(said: String): String {
        val all = said.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val name = all.dropWhile { CommandParser.fold(it) in WHERE }
            .dropLastWhile { w -> CommandParser.fold(w).let { it in PART || Understanding.bare(it) in ENTER || it in WHERE } }
        return name.joinToString(" ")
    }

    private fun score(name: String, title: String, titles: List<String>): Double {
        val words = ScreenRules.words(name); val have = ScreenRules.words(title)
        if (words.isEmpty() || have.isEmpty()) return 0.0
        val same = SecondPass.alike(name, title)
        if (LocalParser.match(name, listOf(title)).isEmpty()) return if (name.length < 5) 0.0 else same
        // "İyi geceler" is not the night light.
        if (!within(name, title)) return minOf(same, SURE - 0.01)
        if (words.size >= have.size) return maxOf(same, 0.95)
        // A part of the title is enough when nothing else on the screen has it.
        val long = have.count { it.length > 3 }
        val part = words.any { it.length > 4 } && words.size * 2 >= long && LocalParser.match(name, titles).size == 1
        return if (part) maxOf(same, 0.88) else minOf(same, SURE - 0.01)
    }

    /** Whether every word is one of the title. A closed list of words also puts together "pil bağlı". */
    private fun within(name: String, title: String): Boolean {
        val have = CommandParser.fold(title).split(" ")
        return name.isNotEmpty() && CommandParser.fold(name).split(" ").all { w -> have.any { it.take(3) == w.take(3) } }
    }

    /**
     * [free] is the open hearing, [closed] the one that only knows the words on the screen, and
     * [catalog] the one that knows our commands and [narrow] the one that knows only the titles.
     * All but the first are empty when they were not sure. [doubted] is what the narrow one heard, sure or not,
     * or null when it did not listen. [clear] tells that [free] comes from the good ear: the others may
     * put a short word right, but not turn a different sentence into a title.
     */
    fun find(free: String, closed: String, view: View, catalog: String = "", narrow: String = "", doubted: String? = null, clear: Boolean = false): Hit? {
        // The model likes this country better than our name.
        val said = name(free.removePrefix("pakistan"))
        if (clear) exact(said, view)?.let { if (!Understanding.refuses(free)) return Hit(it, true) }
        if (said.isEmpty() && closed.isEmpty() && narrow.isEmpty() || Understanding.refuses(free) || Understanding.refuses(closed) || Understanding.refuses(catalog)) return null
        val second = name(closed).takeIf { it.isNotEmpty() && SecondPass.alike(said, it) >= 0.5 }
        val titles = view.titles.map { it.substringBefore(',').trim() }.filter { it.isNotEmpty() }.distinctBy(CommandParser::fold)
        val best = titles.filter { !clear || SecondPass.alike(said, it) >= PLAUSIBLE || LocalParser.match(said, listOf(it)).isNotEmpty() }.map { t ->
            val open = score(said, t, titles)
            // An unclear voice is often heard right only by the two that know what to expect.
            val seen = if (said.split(" ").size > t.split(" ").size + 2 || name(closed).length < 4 || score(name(closed), t, titles) < 0.95) 0.0
                else if (score(name(catalog), t, titles) >= SURE) 0.9 else 0.75
            // It turns "konuş" into "konum", so alone it is only good for a question.
            val only = if (said.split(" ").size > t.split(" ").size + 2 || !within(name(narrow), t) || score(name(narrow), t, titles) < SURE) 0.0
                else if (open >= PERHAPS && said.length > 5 || within(name(closed), t) && score(name(closed), t, titles) >= SURE) 0.9 else 0.75
            // A clear word that is nearly a title may just be another word.
            val near = if (doubted != null && open < 0.95 && said.length <= 5) minOf(open, SURE - 0.01) else open
            t to maxOf(maxOf(near, seen, only), second?.let { 0.4 * SecondPass.alike(said, t) + 0.6 * score(it, t, titles) } ?: 0.0)
        }.sortedByDescending { it.second }
        val first = best.firstOrNull()?.takeIf { it.second >= PERHAPS } ?: return null
        val lead = first.second - (best.getOrNull(1)?.second ?: 0.0)
        if (lead < AHEAD && first.second < 0.99) return null
        // One short word in a noisy room: whoever knows only the titles must have heard it too.
        val alone = doubted != null && " " !in said && score(name(doubted), first.first, titles) < PERHAPS
        return Hit(first.first, first.second >= SURE && !alone)
    }

    /** The title that is [said] letter by letter. */
    fun exact(said: String, view: View): String? {
        val name = CommandParser.fold(name(said))
        return view.titles.map { it.substringBefore(',').trim() }.firstOrNull { name.isNotEmpty() && CommandParser.fold(it) == name }
    }

    /** "Konum" in front of a row with that name is no question about the location. */
    fun beats(steps: List<LocalTask>) = yields(steps) || steps.singleOrNull().let { it is LocalTask.Run && Catalog.entries[it.id]?.kind != 'P' }

    /** A page of the settings that is not on the screen right now, for somebody who is already in them. */
    fun page(free: String): List<LocalTask> {
        val said = name(free)
        if (said.isEmpty() || said.split(" ").size > 4 || Understanding.refuses(free)) return emptyList()
        return listOf("$said ayarlarını aç", "$said sayfasını aç").firstNotNullOfOrNull { s -> Understanding.of(s).steps.takeIf(::pages) }.orEmpty()
    }

    /** Whether something on the screen may be meant instead. The name of an app was only guessed from "konuma gir". */
    fun yields(steps: List<LocalTask>) = steps.isEmpty() || pages(steps) || steps.singleOrNull() is LocalTask.OpenApp

    /** Whether all this does is open pages of the settings. */
    fun pages(steps: List<LocalTask>) = steps.isNotEmpty() && steps.all { it is LocalTask.Run && Catalog.entries[it.id]?.kind == 'P' }

    /** All that can be said to a screen, for a recogniser that knows nothing else. */
    fun narrow(labels: List<String>): List<String> {
        val titles = labels.map { it.substringBefore(',') }.take(80)
        val whole = titles.map { it.lowercase(java.util.Locale("tr")).split(Regex("[^\\p{L}]+")).filter(String::isNotEmpty).joinToString(" ") }
        val names = (whole + LocalParser.spokenForms(titles)).filter { it.length > 2 }.distinct()
        return (names.flatMap { listOf("${CommandParser.WAKE_WORD} $it", it, "${CommandParser.WAKE_WORD} $it gir", "${CommandParser.WAKE_WORD} $it aç") } + CommandParser.WAKE_WORD).distinct()
    }

    /** Whole titles for the recogniser, so it does not have to put them together from single words. */
    fun phrases(labels: List<String>): List<String> = labels.map { label ->
        label.substringBefore(',').lowercase(java.util.Locale("tr")).split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
    }.filter { it.size in 2..6 }.map { it.joinToString(" ") }.distinct().take(80)
}
