package com.nxg.openclawproot.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Counts how many everyday sentences are understood, and how many cause something wrong. */
class UnderstandingTest {
    /** All of these are from the diary of the first user. */
    @Test fun slidingAsItIsReallyHeard() {
        for (s in listOf("aşağılık aydır", "aşağı kalır", "aşağılık aittir", "aşağı aydır", "aşağı kaydı", "biraz aşağı kaydır")) assertEquals(s, listOf(LocalTask.Scroll("asagi")), Understanding.of(s).steps)
        for (s in listOf("yukarı kaldır", "yukarı kalır", "yukarı kaydır")) assertEquals(s, listOf(LocalTask.Scroll("yukari")), Understanding.of(s).steps)
        for (s in listOf("aşağılık", "aşağılık herif", "aşağı kaydırma", "bu kitap ona aittir", "yemek kalır", "fiyatlar aşağı kalır mı")) assertEquals(s, emptyList<LocalTask>(), Understanding.of(s).steps)
    }

    @Test fun homeNeedsNoVerb() {
        for (s in listOf("ana sayfa", "ana ekran", "ana ekrana dön")) assertEquals(s, listOf(LocalTask.Device(Command(Action.HOME))), Understanding.of(s).steps)
        for (s in listOf("ana", "sayfa", "ana fikir", "ana sayfa çok güzel olmuş")) assertEquals(s, emptyList<LocalTask>(), Understanding.of(s).steps)
    }

    @Test fun stopAndCloseAlone() {
        assertTrue(FollowUp.ends("dur") && FollowUp.leaves("kapat") && FollowUp.leaves("bunu kapat"))
        assertFalse(FollowUp.leaves("telefonu kapat") || FollowUp.leaves("kapatma") || FollowUp.ends("durum"))
        // Right after the torch it is still about the torch.
        assertEquals(listOf(LocalTask.Device(Command(Action.TORCH, on = false))), Understanding.of("kapat", before = Before(Command(Action.TORCH, on = true))).steps)
        assertEquals(emptyList<LocalTask>(), Understanding.of("kapat").steps)
        assertEquals(emptyList<LocalTask>(), Understanding.of("dur").steps)
    }

    private val apps = listOf("whatsapp", "youtube", "spotify", "instagram")

    private fun understood(text: String): String = Understanding.of(text, now = 22 * 60).let { m -> m.ask?.let { "? $it" } ?: show(m.steps) }

    private fun show(steps: List<LocalTask>) = if (steps.isEmpty()) "-" else steps.joinToString("; ") { s ->
        when (s) {
            is LocalTask.Device -> s.command.run { when (action) {
                Action.TORCH, Action.WIFI, Action.BLUETOOTH, Action.MOBILE_DATA, Action.AIRPLANE -> "$action ${if (on) "on" else "off"}"
                Action.VOLUME_SET, Action.BRIGHTNESS_SET -> "$action $percent"
                Action.OPEN_APP -> "OPEN $app"
                else -> action.name
            } }
            is LocalTask.Tap -> "TAP " + (s.no ?: s.name)
            // An app that does not exist is only answered with "yok".
            is LocalTask.OpenApp -> if (apps.any { s.name.startsWith(it) }) "APP ${s.name}" else "-"
            is LocalTask.Scroll -> "SCROLL ${s.direction}"
            is LocalTask.Run -> "RUN ${s.id}"
            is LocalTask.Web -> Catalog.entries.values.firstOrNull { it.kind == 'W' && it.run == s.text }?.let { "RUN ${it.id}" } ?: "WEB ${s.text}"
            is LocalTask.Alarm -> "ALARM ${s.hour}:${"%02d".format(s.minute)}"
            is LocalTask.Timer -> "TIMER ${s.seconds}"
            LocalTask.Recents -> "RECENTS"
            else -> s.toString()
        }
    }

    /** Names keep their endings, because matching them with the screen removes those: "pile" for "pil". */
    private fun same(want: String, got: String): Boolean {
        val a = want.split("; "); val b = got.split("; ")
        return a.size == b.size && a.zip(b).all { (w, g) ->
            w == g || listOf("TAP ", "APP ").any { w.startsWith(it) && g.startsWith(it) &&
                LocalParser.match(g.drop(4), listOf(w.drop(4))).isNotEmpty() }
        }
    }

    /** Doing something that was not asked is worse than not understanding, so that must stay at zero. */
    private fun atLeast(percent: Int, file: String) {
        val (good, wrong) = measure(file)
        assertEquals("wrong actions in $file", 0, wrong)
        assertTrue("$file: $good percent", good >= percent)
    }

    private fun measure(file: String): Pair<Int, Int> {
        val lines = javaClass.getResource("/$file")!!.readText().lines().filter { '|' in it && !it.startsWith("#") }
        var good = 0; var wrong = 0
        for (line in lines) {
            val (text, want) = line.split("|").map { it.trim() }
            val got = understood(text)
            if (same(want, got)) good++ else {
                if (got != "-" && !got.startsWith("?")) wrong++
                val g = IntentModel.phone?.guess(text)
                println("ANLAMA $file: $text | $want | $got | ${g?.name} ${"%.2f".format(g?.sure)} ${g?.strange} ${IntentModel.words(text)}")
            }
        }
        println("ANLAMA-OZET $file dogru=$good/${lines.size} yanlis-islem=$wrong")
        return good * 100 / lines.size to wrong
    }

    @Test fun development() { atLeast(100, "anlama-gelistirme.txt") }
    @Test fun heldOut() { atLeast(95, "anlama-ayri.txt") }
    @Test fun last() { atLeast(85, "anlama-son.txt") }
    @Test fun hard() { atLeast(95, "anlama-zor.txt") }

    @Test fun catalogExam() { atLeast(85, "anlama-komut-kor.txt") }
    @Test fun trapsDoNothing() { atLeast(95, "anlama-tuzak.txt") }
    @Test fun catalogExam3() { atLeast(80, "anlama-komut-kor3.txt") }
    @Test fun catalogExam2() { atLeast(80, "anlama-komut-kor2.txt") }

    /** Everyday talk must not start anything. */
    @Test fun chatterDoesNothing() {
        for (l in javaClass.getResource("/anlama-sohbet.txt")!!.readText().lines().filter { it.isNotBlank() })
            assertTrue("$l: ${understood(l)}", Understanding.of(l).steps.none { it is LocalTask.Run })
    }

    /** Three hearings of 154 spoken sentences, taken from the phone. Prints what goes wrong. */
    @Test fun heardOnThePhone() {
        var right = 0; var wrong = 0; var all = 0
        for (line in javaClass.getResource("/duyulan.tsv")!!.readText().lines().filter { it.isNotBlank() }) {
            val (id, free, screen, sure, catalog) = line.split("\t")
            val (catalogSure, want) = line.split("\t").drop(5)
            val steps = SecondPass.understand(SecondPass.Heard(free, screen, sure == "true", catalog, catalogSure == "true"), false).steps
            val got = show(steps)
            if (want in setOf("?", "NUM", "TYPE")) { println("SES $id $got"); continue }
            all++
            if (got == want) right++ else { if (got != "-") wrong++; println("SES $id $free / $screen / $catalog: $got, beklenen $want") }
        }
        println("ANLAMA-OZET ses dogru=$right/$all yanlis-islem=$wrong")
        assertTrue("$right of $all, $wrong wrong", right >= 130 && wrong <= 2)
    }

    /** What the phone really heard in the voice test of 2026-12-29. */
    @Test fun twoHearings() {
        fun of(free: String, catalog: String, screen: String = "") = show(SecondPass.understand(SecondPass.Heard("asistan $free", "asistan $screen", screen != "", "asistan $catalog", true), false).steps)
        assertEquals("RUN veritasarruf.on", of("veli tasarrufunda aç", "veri tasarrufunu aç"))
        assertEquals("RUN zaratma", of("zarar", "zar at"))
        assertEquals("-", of("bana bir masal anlat", "bana bir zar at"))
        assertEquals("-", of("karanlık temayı kapatın var", "karanlık temayı kapat mı"))
        assertEquals("-", of("konumu kapatma", "konumu kapat", "konumu kapat"))
        assertEquals("-", of("alarm larımı göster", "bugün maç var", "alarm yirmi göster"))
    }

    /** The model file has to be trained again whenever a command is added. */
    @Test fun modelKnowsEveryCommand() {
        assertEquals(Catalog.entries.keys + IntentModel.NONE, IntentModel.phone!!.names.toSet())
        val missed = Catalog.entries.values.filter { it.kind !in "TP" }.flatMap { e ->
            e.phrases.filter { p -> understood(p) != "RUN ${e.id}" }.map { "${e.id}: $it > ${understood(it)}" } }
        missed.forEach { println("KENDI $it") }
        println("ANLAMA-OZET kendi-ornekleri-kacan=${missed.size}/${Catalog.entries.values.filter { it.kind !in "TP" }.sumOf { it.phrases.size }}")
        assertTrue("${missed.size}", missed.size < 30)
    }

    /** What the closed vocabulary hears must mean the same as before. */
    @Test fun knownPhrasesDidNotChange() {
        for (p in CommandParser.grammar) {
            val old = CommandParser.parse(p)
            if (old.isNotEmpty()) assertEquals(p, old.map { LocalTask.Device(it) }, Understanding.of(p).steps)
        }
    }

    @Test fun remembersWhatWasJustDone() {
        fun next(last: Command, text: String) = (Understanding.of(text, before = Before(last)).steps.singleOrNull() as? LocalTask.Device)?.command
        val torch = Command(Action.TORCH, on = true)
        val louder = Command(Action.VOLUME_UP)
        assertEquals(torch.copy(on = false), next(torch, "kapat"))
        assertEquals(torch.copy(on = false), next(torch, "kapatır mısın"))
        assertEquals(louder, next(louder, "biraz daha"))
        assertEquals(Action.VOLUME_DOWN, next(louder, "çok oldu")?.action)
        assertEquals(Action.VOLUME_DOWN, next(louder, "biraz kıs")?.action)
        assertEquals(Action.BRIGHTNESS_UP, next(Command(Action.BRIGHTNESS_DOWN), "geri al")?.action)
        assertEquals(null, next(Command(Action.REBOOT), "tekrar"))
        assertTrue(Understanding.of("kapat").steps.isEmpty())
        assertTrue(Understanding.of("biraz daha").steps.isEmpty())
    }

    @Test fun usesTheAnswerToItsQuestion() {
        fun answer(topic: Topic, text: String) = show(Understanding.of(text, before = Before(asked = topic)).steps)
        assertEquals("WIFI off", answer(Topic.WIFI, "kapat"))
        assertEquals("AIRPLANE on", answer(Topic.AIRPLANE, "açılsın"))
        assertEquals("VOLUME_DOWN", answer(Topic.VOLUME, "biraz kıs"))
        assertEquals("VOLUME_SET 40", answer(Topic.VOLUME, "kırk yap"))
        // Something else was said instead of an answer.
        assertEquals("TORCH on", answer(Topic.WIFI, "feneri aç"))
        assertEquals("-", answer(Topic.WIFI, "boş ver"))
    }

    @Test fun tomorrowOnlyWhenTheClockAppWouldRingTomorrow() {
        assertEquals(listOf(LocalTask.Alarm(7, 0)), Understanding.of("yarın yedide alarm kur", now = 20 * 60).steps)
        assertTrue(Understanding.of("yarın yedide alarm kur", now = 5 * 60).steps.isEmpty())
    }

    @Test fun powerIsNeverAGuess() {
        for (s in listOf("telefonu kapattım", "telefonu masaya koy kapıyı kapat", "yeniden başlattım", "telefonu kapatma", "telefon kapalı mı",
            "işe yeniden başladım", "filmi yeniden başlat"))
            assertTrue(s, Understanding.of(s).steps.none { it is LocalTask.Device && it.command.needsConfirmation })
    }
}
